package com.example.agent.bench;

import com.example.agent.world.FaultMode;
import com.example.agent.world.FaultPlan;
import com.example.agent.world.World;
import com.example.settle.journal.EventType;
import com.example.settle.journal.JournalEvent;
import com.example.settle.journal.SagaJournal;
import com.example.settle.reconcile.DiffItem;
import com.example.settle.reconcile.DiffType;
import com.example.settle.reconcile.Healer;
import com.example.settle.reconcile.HealingTarget;
import com.example.settle.reconcile.InternalRecord;
import com.example.settle.reconcile.ReconciliationReport;
import com.example.settle.reconcile.Reconciler;
import com.example.settle.reconcile.StatementLine;
import com.example.settle.saga.SagaExecutor;
import com.example.settle.saga.SagaOptions;
import com.example.settle.saga.SagaOutcome;
import com.example.settle.saga.SagaStep;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * 评测:同样的 200 笔订单、同样的故障,换五种恢复配置,看最后账和货各错多少。
 *
 * <p>随机全部由固定 seed 派生,所以数字可复现。
 */
public final class SettlementBench {

    public static final int DEFAULT_SAGAS = 200;

    public record Config(String id, String label, SagaOptions options, boolean reconcile) {
    }

    public static final List<Config> CONFIGS = List.of(
            new Config("C0", "裸执行(无意图/无重试/无补偿)", SagaOptions.bare(), false),
            new Config("C1", "+重试", SagaOptions.retryOnly(), false),
            new Config("C2", "+写前意图 +对账自愈", SagaOptions.intentOnly(), true),
            new Config("C3", "+逆序补偿(超时当失败)", SagaOptions.withCompensation(), true),
            new Config("C4", "超时挂起 + 补偿 + 对账", SagaOptions.correct(), true)
    );

    public record Result(String configId, String label, int sagas, int completed, int fundDiff,
                         String netGap, int moneyWrong, int stuck, int manual, int calls,
                         Map<String, Integer> diffs, int manualDiff) {
    }

    public static List<Result> runAll() {
        return runAll(DEFAULT_SAGAS, 20261130L);
    }

    public static List<Result> runAll(int sagas, long seed) {
        List<Result> results = new ArrayList<>();
        for (Config config : CONFIGS) {
            results.add(run(config, sagas, seed));
        }
        return results;
    }

    public static Result run(Config config, int sagas, long seed) {
        World world = new World();
        SagaJournal journal = new SagaJournal();
        SagaExecutor executor = new SagaExecutor(world.tools(), journal);

        Random rnd = new Random(seed);
        Map<String, String> orderBySaga = new LinkedHashMap<>();
        List<SagaOutcome> outcomes = new ArrayList<>();
        for (int i = 1; i <= sagas; i++) {
            String sagaId = String.format("S%03d", i);
            String orderId = "ORD-" + (100000 + i);
            orderBySaga.put(sagaId, orderId);
            BigDecimal amount = BigDecimal.valueOf(59L + rnd.nextInt(440)).setScale(2);

            FaultPlan plan = new FaultPlan();
            FaultMode fault = pick(rnd);
            if (fault != null) {
                int step = 1 + rnd.nextInt(6);
                // 一多半是"抖一下",重试能过;剩下的是真坏了
                int times = rnd.nextDouble() < 0.55 ? 1 : 99;
                plan.at(sagaId, "S" + step, fault, times);
                if (rnd.nextDouble() < 0.25) {
                    plan.at(sagaId, "S" + (1 + rnd.nextInt(step)), FaultMode.COMPENSATION_FAIL, 99);
                }
            }
            world.faults(plan);
            outcomes.add(executor.run(sagaId, steps(orderId, amount), config.options()));
        }

        // 对账在所有配置下都跑一遍:它是"探针",不是"功能开关"。
        // 区别只在于,谁能真的把差异修掉。
        Map<String, String> status = statusOf(world, orderBySaga);
        ReconciliationReport found = reconciler()
                .reconcile(internals(journal), statements(world), status);

        int manualDiff = 0;
        ReconciliationReport after = found;
        if (config.reconcile()) {
            Healer.Result healed = new Healer(new WorldHealer(world, orderBySaga, journal)).apply(found);
            manualDiff = healed.manual().size();
            after = reconciler().reconcile(internals(journal), statements(world),
                    statusOf(world, orderBySaga));
        }

        Map<String, String> finalStatus = statusOf(world, orderBySaga);
        int moneyWrong = 0;
        int stuck = 0;
        int completed = 0;
        for (Map.Entry<String, String> e : orderBySaga.entrySet()) {
            BigDecimal net = netFor(world, e.getKey());
            String st = finalStatus.get(e.getKey());
            // "钱货说反":扣了钱单子却取消了 / 没净扣款单子却已付已发 / 凭空多退了一笔
            if (net.signum() < 0 && (st.equals("CANCELLED") || st.equals("NONE"))) {
                moneyWrong++;
            } else if (net.signum() > 0) {
                moneyWrong++;
            } else if (net.signum() == 0 && (st.equals("PAID") || st.equals("SHIPPED"))) {
                moneyWrong++;
            }
            // "钱收了但流程没走完":订单还在 PENDING 或 PAID
            if (net.signum() < 0 && (st.equals("PENDING") || st.equals("PAID"))) {
                stuck++;
            }
            if (st.equals("SHIPPED")) {
                completed++;
            }
        }

        Map<String, Integer> diffs = new LinkedHashMap<>();
        for (DiffType type : DiffType.values()) {
            diffs.put(type.name(), found.count(type));
        }

        int manualSaga = (int) outcomes.stream().filter(o -> !o.manualTasks().isEmpty()).count();

        return new Result(config.id(), config.label(), sagas, completed, found.total(),
                after.gap().setScale(2, RoundingMode.HALF_UP).toPlainString(),
                moneyWrong, stuck, manualSaga, world.calls(), diffs, manualDiff);
    }

    private static Map<String, String> statusOf(World world, Map<String, String> orderBySaga) {
        Map<String, String> status = new LinkedHashMap<>();
        orderBySaga.forEach((saga, order) -> status.put(saga, world.status(order).name()));
        return status;
    }

    private static FaultMode pick(Random rnd) {
        if (rnd.nextDouble() > 0.6) {
            return null;
        }
        int roll = rnd.nextInt(100);
        if (roll < 30) {
            return FaultMode.FAIL_BEFORE;
        }
        if (roll < 55) {
            return FaultMode.FAIL_AFTER;
        }
        if (roll < 78) {
            return FaultMode.TIMEOUT_AFTER;
        }
        return FaultMode.TIMEOUT_BEFORE;
    }

    public static List<SagaStep> steps(String orderId, BigDecimal amount) {
        return List.of(
                SagaStep.reversible("S1", "createOrder", Map.of("orderId", orderId),
                        "cancelOrder", Map.of("orderId", orderId)),
                SagaStep.reversible("S2", "reserveStock", Map.of("sku", "SKU-9", "qty", 1),
                        "releaseStock", Map.of("sku", "SKU-9", "qty", 1)),
                SagaStep.reversibleFunds("S3", "charge",
                        Map.of("orderId", orderId, "amount", amount.toPlainString()),
                        "refund", Map.of("orderId", orderId)),
                SagaStep.reversible("S4", "markPaid", Map.of("orderId", orderId),
                        "markPending", Map.of("orderId", orderId)),
                SagaStep.irreversible("S5", "ship", Map.of("orderId", orderId)),
                SagaStep.irreversible("S6", "notify", Map.of("orderId", orderId))
        );
    }

    public static Reconciler reconciler() {
        return new Reconciler(Set.of("PAID", "SHIPPED", "CANCELLED"));
    }

    public static List<InternalRecord> internals(SagaJournal journal) {
        Map<String, InternalRecord> byKey = new LinkedHashMap<>();
        for (JournalEvent e : journal.all()) {
            if (e.idempotencyKey() == null || e.idempotencyKey().isBlank()) {
                continue;
            }
            if (!e.args().containsKey("amount")) {
                continue;
            }
            BigDecimal amount = new BigDecimal(String.valueOf(e.args().get("amount")));
            BigDecimal signed = "refund".equals(e.tool()) ? amount : amount.negate();
            InternalRecord.Status status = switch (e.type()) {
                case INTENT -> InternalRecord.Status.ABSENT;
                case STEP_SUCCEEDED, COMPENSATION_SUCCEEDED -> InternalRecord.Status.SUCCEEDED;
                case STEP_UNCERTAIN -> InternalRecord.Status.UNCERTAIN;
                case STEP_FAILED, COMPENSATION_FAILED -> InternalRecord.Status.FAILED;
                default -> null;
            };
            if (status == null) {
                continue;
            }
            byKey.put(e.idempotencyKey(), new InternalRecord(e.idempotencyKey(), e.sagaId(),
                    e.stepId(), e.tool(), signed, status));
        }
        return List.copyOf(byKey.values());
    }

    public static List<StatementLine> statements(World world) {
        List<StatementLine> lines = new ArrayList<>();
        long now = System.currentTimeMillis();
        for (World.Txn txn : world.ledger()) {
            lines.add(new StatementLine(txn.statementId(), txn.key(), txn.sagaId(),
                    txn.debit() ? StatementLine.Direction.DEBIT : StatementLine.Direction.CREDIT,
                    txn.amount(), StatementLine.StatementStatus.SUCCESS, now));
        }
        return lines;
    }

    public static BigDecimal netFor(World world, String sagaId) {
        return world.ledger().stream().filter(t -> t.sagaId().equals(sagaId))
                .map(t -> t.debit() ? t.amount().negate() : t.amount())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** 自愈落地:只补记录、补状态,不动钱。 */
    private static final class WorldHealer implements HealingTarget {

        private final World world;
        private final Map<String, String> orderBySaga;
        private final SagaJournal journal;

        private WorldHealer(World world, Map<String, String> orderBySaga, SagaJournal journal) {
            this.world = world;
            this.orderBySaga = orderBySaga;
            this.journal = journal;
        }

        @Override
        public void backfillEntry(DiffItem item) {
            // 钱已经在外面了,这里把内部台账补上 —— 补的是记录,不是钱
            String tool = item.internalAmount().signum() > 0 ? "refund" : "charge";
            journal.append(item.sagaId(), item.stepId(), EventType.STEP_SUCCEEDED, tool,
                    item.key(), Map.of("amount", item.externalAmount().abs().toPlainString()),
                    Map.of("source", "reconcile"), "对账补记");
        }

        @Override
        public void applyBusinessStatus(DiffItem item) {
            // 钱扣了、单还停在 PENDING:只能"承认现状"推到 PAID,
            // 但推到 PAID 不等于这单做完了 —— 后面还有发货和通知。
            String orderId = orderBySaga.get(item.sagaId());
            if (orderId != null && world.status(orderId) == World.OrderStatus.PENDING) {
                world.tools().get("markPaid").call(Map.of("orderId", orderId), "heal:" + orderId);
            }
        }

        @Override
        public void closeIntent(DiffItem item) {
            // 没产生任何结果,关掉意图即可
        }
    }

    public static String table(List<Result> results) {
        StringBuilder sb = new StringBuilder();
        sb.append("| 配置 | 走完全程 | 对账差异 | 净差额 | 钱货说反 | 卡在中间态 | 需人工 | 调用次数 |\n");
        sb.append("|---|---|---|---|---|---|---|---|\n");
        for (Result r : results) {
            sb.append("| ").append(r.configId()).append(' ').append(r.label())
                    .append(" | ").append(r.completed())
                    .append(" | ").append(r.fundDiff())
                    .append(" | ").append(r.netGap())
                    .append(" | ").append(r.moneyWrong())
                    .append(" | ").append(r.stuck())
                    .append(" | ").append(r.manual())
                    .append(" | ").append(r.calls())
                    .append(" |\n");
        }
        return sb.toString();
    }

    private SettlementBench() {
    }
}
