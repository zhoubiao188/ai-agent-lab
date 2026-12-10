package com.example.life.bench;

import com.example.life.clock.Clock;
import com.example.life.db.Db;
import com.example.life.engine.LifecycleExecutor;
import com.example.life.life.IdemStore;
import com.example.life.life.JdbcIdemStore;
import com.example.life.notify.NotifyService;
import com.example.life.order.ChargeService;
import com.example.life.order.PaymentGateway;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 生命周期评测。做法是**把时间轴摊平**:所有订单的所有重试尝试先变成事件,
 * 按模拟时间排序,再逐个推时钟执行。清扫任务按小时跑一次。
 *
 * <p>为什么不用多线程?这一篇问的是"键在该重试的时候还在不在",那是时间的函数,
 * 并发是另一篇(Day09)的题目。用单线程 + 虚拟时钟,每个数字才能归因到某一个配置。
 */
public final class LifecycleBench {

    private static final int ORDERS = 120;
    private static final long HOUR = 3_600_000L;
    private static final long DAY = 86_400_000L;
    private static final long T0 = LocalDateTime.of(2026, 12, 1, 0, 0)
            .atZone(ZoneId.of("Asia/Shanghai")).toInstant().toEpochMilli();

    private LifecycleBench() {
    }

    public static List<BenchRow> runAll() {
        List<BenchConfig> configs = List.of(
                BenchConfig.none(),
                BenchConfig.fixedOneHour(),
                BenchConfig.fixedOneDay(),
                BenchConfig.fixedOneDayWithLedger(),
                BenchConfig.tiered(),
                BenchConfig.tieredWithLedger());
        List<Scenario> scenarios = List.of(
                Scenario.fastRetry(),
                Scenario.offlineQueue(),
                Scenario.batchReconcile());

        List<BenchRow> rows = new ArrayList<>();
        int seq = 0;
        for (BenchConfig config : configs) {
            for (Scenario scenario : scenarios) {
                rows.add(run(config, scenario, ORDERS, seq++));
            }
        }
        return rows;
    }

    public static BenchRow run(BenchConfig config, Scenario scenario, int orders, int seq) {
        Db db = Db.inMemory("life-" + seq + "-" + System.nanoTime(), config.ledgerConstraint());
        Clock.Virtual clock = new Clock.Virtual(T0);
        IdemStore store = new JdbcIdemStore(db, config.policy());
        PaymentGateway gateway = new PaymentGateway(db, config.ledgerConstraint());
        ChargeService charges = new ChargeService(db, gateway);
        NotifyService notifier = new NotifyService(db);
        LifecycleExecutor executor = new LifecycleExecutor(config.policy(), store, charges, notifier);

        // 40% 的订单在"钱出去了、单还没改"这一步被kill。这是重复支付的主来源,
        // 也是唯一能让"状态机已经够了"这种说法现原形的手段。
        java.util.Set<String> crashed = new java.util.HashSet<>();
        charges.crashPlan(orderId -> {
            int i = Integer.parseInt(orderId.substring(1));
            return i % 5 < 2 && crashed.add(orderId);
        });

        // 1、建单 + 造事件。订单 i 的基准时间错开 30 秒,避免全部挤在同一毫秒。
        Map<String, String> firstBody = new HashMap<>();
        Map<String, Integer> drift = new HashMap<>();
        List<Event> events = new ArrayList<>();
        for (int i = 0; i < orders; i++) {
            String orderId = "O" + i;
            long base = T0 + i * 30_000L;
            charges.createOrder(orderId, "SKU-1",
                    new BigDecimal("19.90").add(new BigDecimal(i % 7)), T0);
            for (int a = 0; a < scenario.attempts(); a++) {
                events.add(new Event(base + scenario.retryOffsetsMillis().get(a), orderId, "u:k" + i));
            }
        }
        events.sort(Comparator.comparingLong(Event::time));

        // 2、按模拟时间推进。清扫任务每小时一次,和真实系统里的 @Scheduled 一致。
        long hotPeak = 0;
        int attempts = 0;
        int executions = 0;
        int blocked = 0;
        int replayed = 0;
        List<Long> latencies = new ArrayList<>();
        Map<String, Integer> chargesPerOrder = new HashMap<>();
        Map<String, Integer> notifyPerOrder = new HashMap<>();

        for (Event e : events) {
            while (e.time() - clock.nowMillis() >= HOUR) {
                clock.advance(HOUR);
                store.sweep(clock.nowMillis());
                hotPeak = Math.max(hotPeak, store.hotRows());
            }
            clock.advance(e.time() - clock.nowMillis());

            long start = System.nanoTime();
            LifecycleExecutor.Outcome outcome = executor.charge(e.key(), e.orderId(), "SKU-1",
                    amountFor(e.orderId()), clock.nowMillis());
            latencies.add(System.nanoTime() - start);
            attempts++;

            if (outcome.applied()) {
                executions++;
            }
            if (outcome.code() == 200) {
                if (!outcome.applied()) {
                    replayed++;
                }
                String first = firstBody.putIfAbsent(e.orderId(), outcome.body());
                if (first != null && !first.equals(outcome.body())) {
                    drift.merge(e.orderId(), 1, Integer::sum);
                }
            } else {
                blocked++;
            }
            chargesPerOrder.put(e.orderId(), (int) gateway.chargeRows(e.orderId()));
            notifyPerOrder.put(e.orderId(), (int) notifier.countFor(e.orderId()));
        }

        // 3、收尾:推到第 37 天再扫一次。这个时间点刻意选在"冷表还没到期"之前,
        // 否则 90 天冷保留会把行删光,指标就变成 0 看不出差别了。
        long target = T0 + 37 * DAY;
        clock.advance(Math.max(0, target - clock.nowMillis()));
        store.sweep(clock.nowMillis());
        long archiveRows = store.archiveRows();
        long hotFinal = store.hotRows();

        int duplicateOrders = 0;
        int duplicateMoney = 0;
        for (int c : chargesPerOrder.values()) {
            if (c > 1) {
                duplicateOrders++;
                duplicateMoney += c - 1;
            }
        }
        int doubleNotifyCnt = 0;
        for (int c : notifyPerOrder.values()) {
            if (c > 1) {
                doubleNotifyCnt += c - 1;
            }
        }
        int driftCnt = drift.values().stream().mapToInt(Integer::intValue).sum();

        // 中间态:钱已经出去了,订单还停在 CREATED。幂等键管不到它。
        int stuck = 0;
        for (int i = 0; i < orders; i++) {
            String orderId = "O" + i;
            if ("CREATED".equals(charges.statusOf(orderId)) && gateway.chargeRows(orderId) > 0) {
                stuck++;
            }
        }

        return new BenchRow(config.name(), scenario.name(), orders, attempts, executions,
                duplicateOrders, duplicateMoney, doubleNotifyCnt, driftCnt, blocked, replayed,
                stuck, Math.max(hotPeak, hotFinal), archiveRows, avg(latencies), p95(latencies));
    }

    /**
     * 抽样峰值:只用来比较配置之间的量级,不当精确峰值用。
     */
    private static long hotRowsSampled(IdemStore store, int orders) {
        return store.hotRows();
    }

    private static BigDecimal amountFor(String orderId) {
        int i = Integer.parseInt(orderId.substring(1));
        return new BigDecimal("19.90").add(new BigDecimal(i % 7));
    }

    private static double avg(List<Long> xs) {
        return xs.stream().mapToLong(Long::longValue).average().orElse(0) / 1_000_000.0;
    }

    private static double p95(List<Long> xs) {
        if (xs.isEmpty()) {
            return 0;
        }
        List<Long> sorted = new ArrayList<>(xs);
        sorted.sort(Comparator.naturalOrder());
        int idx = (int) Math.min(sorted.size() - 1L, Math.round(sorted.size() * 0.95) - 1);
        return sorted.get(Math.max(0, idx)) / 1_000_000.0;
    }

    private record Event(long time, String orderId, String key) {
    }
}
