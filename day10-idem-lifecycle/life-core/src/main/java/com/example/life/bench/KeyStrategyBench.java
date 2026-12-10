package com.example.life.bench;

import com.example.life.clock.Clock;
import com.example.life.db.Db;
import com.example.life.engine.LifecycleExecutor;
import com.example.life.key.KeyStrategy;
import com.example.life.key.KeyStrategy.KeyContext;
import com.example.life.life.IdemStore;
import com.example.life.life.JdbcIdemStore;
import com.example.life.notify.NotifyService;
import com.example.life.order.ChargeService;
import com.example.life.order.PaymentGateway;
import com.example.life.retention.RetentionPolicy;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * 键策略评测。这一场把 TTL 固定成"30 天,绝不会过期",
 * 于是两笔钱的差异只能来自键本身长什么样 —— 归因干净。
 *
 * <p>意图分布刻意做成四类真实故障:
 * <p>LEGIT_REPEAT(20%):同一个用户真的买两件同样的东西。用来测**误杀**。
 * <p>RECREATED(10%):客户端超时后自己重建了一单。用来测键跟不跟得住。
 * <p>CORRECTED(10%):客户端在重试时改了金额(用了优惠券)。用来测**答错**。
 * <p>REPLANNED(30%):Agent 第 2 次尝试时重新规划,step 编号漂移。Day05 的坑。
 */
public final class KeyStrategyBench {

    private static final int INTENTS = 200;
    private static final long HOUR = 3_600_000L;
    private static final long DAY = 86_400_000L;
    private static final long T0 = LocalDateTime.of(2026, 12, 2, 9, 0)
            .atZone(ZoneId.of("Asia/Shanghai")).toInstant().toEpochMilli();

    private KeyStrategyBench() {
    }

    public static List<KeyRow> runAll() {
        List<KeyRow> rows = new ArrayList<>();
        for (KeyStrategy strategy : KeyStrategy.values()) {
            rows.add(run(strategy));
        }
        return rows;
    }

    public static KeyRow run(KeyStrategy strategy) {
        // 30 天热保留:整场评测里没有任何键会因为时间消失。
        RetentionPolicy policy = new RetentionPolicy("key-bench", 30 * DAY,
                RetentionPolicy.ExpiryAction.HARD_DELETE, 0, true);
        Db db = Db.inMemory("key-" + strategy.name() + "-" + System.nanoTime(), true);
        Clock.Virtual clock = new Clock.Virtual(T0);
        IdemStore store = new JdbcIdemStore(db, policy);
        PaymentGateway gateway = new PaymentGateway(db, true);
        ChargeService charges = new ChargeService(db, gateway);
        NotifyService notifier = new NotifyService(db);
        LifecycleExecutor executor = new LifecycleExecutor(policy, store, charges, notifier);

        List<Intent> intents = new ArrayList<>();
        List<Event> events = new ArrayList<>();
        for (int i = 0; i < INTENTS; i++) {
            Intent it = new Intent(i);
            intents.add(it);
            charges.createOrder(it.orderV1, "SKU-1", it.amount, T0);
            charges.createOrder(it.orderV2, "SKU-1", it.amount, T0);
            events.add(new Event(T0 + i * 20_000L, i, 1));
            events.add(new Event(T0 + i * 20_000L + 40_000L, i, 2));
            events.add(new Event(T0 + i * 20_000L + 6 * HOUR, i, 3));
        }
        events.sort(Comparator.comparingLong(Event::time));

        int attempts = 0;
        int blocked422 = 0;
        java.util.Set<Integer> saw422 = new java.util.HashSet<>();
        for (Event e : events) {
            Intent it = intents.get(e.intent());
            clock.advance(e.time() - clock.nowMillis());

            KeyContext ctx = it.contextAt(e.attempt());
            String key = strategy.keyFor(ctx);
            // 请求指纹统一:只让"键怎么生成"变化,不让"什么算同一个请求"跟着变。
            String hash = KeyStrategy.sha256(ctx.userId() + "|" + ctx.sku() + "|" + ctx.amount());

            LifecycleExecutor.Outcome outcome = executor.charge(key, hash, ctx.orderId(), it.sku,
                    it.amountAt(e.attempt()), clock.nowMillis());
            attempts++;
            if (outcome.code() == 422) {
                blocked422++;
                saw422.add(e.intent());
            }
        }

        // 结算。"扣了几次钱"看**账本行数**,不看响应码。
        int overCharged = 0;
        int dupReplan = 0;
        int dupRecreate = 0;
        int falseReject = 0;
        int wrongAmount = 0;
        int correctedRejected = 0;
        int ok = 0;
        for (Intent it : intents) {
            long rows = gateway.chargeRows(it.orderV1) + gateway.chargeRows(it.orderV2);
            if (it.kind == Kind.LEGIT_REPEAT) {
                if (rows < 2) {
                    falseReject++;
                } else {
                    ok++;
                }
                continue;
            }
            if (rows > 1) {
                overCharged++;
                if (it.kind == Kind.REPLANNED) {
                    dupReplan++;
                }
                if (it.kind == Kind.RECREATED) {
                    dupRecreate++;
                }
                continue;
            }
            if (it.kind == Kind.CORRECTED) {
                BigDecimal charged = gateway.chargedAmount(it.orderV1);
                boolean stale = charged == null || charged.compareTo(it.correctedAmount) != 0;
                if (stale && !saw422.contains(it.idx)) {
                    // 改了金额却没被拦,还返回 200 —— 这才是"答错"。
                    wrongAmount++;
                    continue;
                }
            }
            ok++;
        }

        for (int idx : saw422) {
            if (intents.get(idx).kind == Kind.CORRECTED) {
                correctedRejected++;
            }
        }

        // 双通知:一个意图收到两条以上"支付成功"。复购两次本来就该两条,排除。
        int doubleNotify = 0;
        for (Intent it : intents) {
            if (it.kind == Kind.LEGIT_REPEAT) {
                continue;
            }
            long n = notifier.countFor(it.orderV1) + notifier.countFor(it.orderV2);
            if (n > 1) {
                doubleNotify++;
            }
        }

        return new KeyRow(strategy.label(), INTENTS, attempts, overCharged, dupReplan,
                dupRecreate, falseReject, wrongAmount, correctedRejected, blocked422,
                doubleNotify, ok);
    }

    enum Kind {
        NORMAL, LEGIT_REPEAT, RECREATED, CORRECTED, REPLANNED
    }

    /** 一个"用户意图"的全部可变坐标。哪个坐标会变,决定了哪种键会失效。 */
    static final class Intent {
        final int idx;
        final Kind kind;
        final String userId;
        final String sku;
        final BigDecimal amount;
        final BigDecimal correctedAmount;
        final String taskIdA;
        final String taskIdB;
        final String orderV1;
        final String orderV2;
        final String clientKeyA;
        final String clientKeyB;

        Intent(int i) {
            this.idx = i;
            this.kind = switch (i % 10) {
                case 0, 1 -> Kind.LEGIT_REPEAT;
                case 2 -> Kind.RECREATED;
                case 3 -> Kind.CORRECTED;
                case 4, 5, 6 -> Kind.REPLANNED;
                default -> Kind.NORMAL;
            };
            this.userId = "user-" + i;
            this.sku = "SKU-1";
            this.amount = new BigDecimal("19.90");
            this.correctedAmount = new BigDecimal("9.90");
            this.taskIdA = "task-" + i;
            // 复购是**另一个任务**:用户让 Agent 再买一次,plan 不同、task 不同。
            this.taskIdB = kind == Kind.LEGIT_REPEAT ? "task-" + i + "-b" : taskIdA;
            this.orderV1 = "A" + i;
            this.orderV2 = "B" + i;
            this.clientKeyA = "ck-" + i;
            this.clientKeyB = "ck-" + i + "-b";
        }

        private boolean secondOrder(int attempt) {
            return attempt >= 3
                    && (kind == Kind.LEGIT_REPEAT || kind == Kind.RECREATED || kind == Kind.REPLANNED);
        }

        KeyContext contextAt(int attempt) {
            boolean second = secondOrder(attempt);
            String orderId = second ? orderV2 : orderV1;
            // 只有"客户端重建意图"和"真实复购"才换客户端键;重新规划时客户端键不变,
            // 这样评测里只留下 step 编号这一个变量。
            String clientKey = second && kind != Kind.REPLANNED ? clientKeyB : clientKeyA;
            String taskId = second ? taskIdB : taskIdA;
            // 重规划:第 3 次尝试时 step 编号从 3 漂到 7,订单也重建成 B。
            int stepId = kind == Kind.REPLANNED && attempt >= 3 ? 7 : 3;
            BigDecimal amt = amountAt(attempt);
            return new KeyContext(userId, taskId, stepId, orderId, sku, amt.toPlainString(), clientKey);
        }

        BigDecimal amountAt(int attempt) {
            return kind == Kind.CORRECTED && attempt >= 2 ? correctedAmount : amount;
        }
    }

    private record Event(long time, int intent, int attempt) {
    }
}
