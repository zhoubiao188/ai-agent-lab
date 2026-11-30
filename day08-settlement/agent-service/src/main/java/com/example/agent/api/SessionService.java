package com.example.agent.api;

import com.example.agent.bench.SettlementBench;
import com.example.agent.world.FaultMode;
import com.example.agent.world.FaultPlan;
import com.example.agent.world.World;
import com.example.settle.journal.JournalEvent;
import com.example.settle.journal.SagaJournal;
import com.example.settle.reconcile.DiffItem;
import com.example.settle.reconcile.DiffType;
import com.example.settle.reconcile.Healer;
import com.example.settle.reconcile.HealingTarget;
import com.example.settle.reconcile.ReconciliationReport;
import com.example.settle.saga.SagaExecutor;
import com.example.settle.saga.SagaOptions;
import com.example.settle.saga.SagaOutcome;
import com.example.settle.saga.StepOutcome;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

/** 演示用的会话:一个世界、一本日志,反复跑。 */
@Service
public class SessionService {

    private final World world = new World();
    private final SagaJournal journal = new SagaJournal();
    private final SagaExecutor executor = new SagaExecutor(world.tools(), journal);
    private final AtomicInteger counter = new AtomicInteger();
    private final Map<String, String> orderBySaga = new LinkedHashMap<>();

    public synchronized Map<String, Object> run(RunRequest request) {
        int index = counter.incrementAndGet();
        String sagaId = request.sagaIdOrDefault(index);
        String orderId = request.orderIdOrDefault(index);
        BigDecimal amount = new BigDecimal(request.amountOrDefault());
        orderBySaga.put(sagaId, orderId);

        SagaOptions options = optionsFor(request.configOrDefault());
        FaultPlan plan = new FaultPlan();
        if (request.faultStep() != null && !request.faultStep().isBlank()
                && request.faultMode() != null && !request.faultMode().isBlank()) {
            plan.at(sagaId, request.faultStep(), FaultMode.valueOf(request.faultMode()));
        }
        world.faults(plan);

        long before = journal.size();
        SagaOutcome outcome = executor.run(sagaId, SettlementBench.steps(orderId, amount), options);
        List<JournalEvent> events = journal.ofSaga(sagaId);

        Map<String, Object> view = new LinkedHashMap<>();
        view.put("sagaId", sagaId);
        view.put("orderId", orderId);
        view.put("amount", amount.toPlainString());
        view.put("config", request.configOrDefault());
        view.put("state", outcome.state().name());
        view.put("reason", outcome.reason());
        view.put("forward", outcome.forward().stream().map(SessionService::step).toList());
        view.put("compensations", outcome.compensations().stream().map(SessionService::step).toList());
        view.put("manual", outcome.manualTasks());
        view.put("orderStatus", world.status(orderId).name());
        view.put("netAmount", SettlementBench.netFor(world, sagaId).toPlainString());
        view.put("calls", outcome.calls());
        view.put("events", events.stream().map(SessionService::event).toList());
        view.put("newEvents", journal.size() - before);
        return view;
    }

    public static Map<String, Object> step(StepOutcome s) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("stepId", s.stepId());
        m.put("tool", s.tool());
        m.put("status", s.status().name());
        m.put("attempts", s.attempts());
        m.put("elapsedMillis", s.elapsedMillis());
        m.put("message", s.message());
        return m;
    }

    public static Map<String, Object> event(JournalEvent e) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("seq", e.seq());
        m.put("stepId", e.stepId());
        m.put("type", e.type().name());
        m.put("tool", e.tool());
        m.put("note", e.note());
        return m;
    }

    public synchronized Map<String, Object> reconcile() {
        Map<String, String> status = new LinkedHashMap<>();
        orderBySaga.forEach((saga, order) -> status.put(saga, world.status(order).name()));
        ReconciliationReport report = SettlementBench.reconciler()
                .reconcile(SettlementBench.internals(journal), SettlementBench.statements(world), status);

        Map<String, Object> view = new LinkedHashMap<>();
        view.put("items", report.items().stream().map(SessionService::diff).toList());
        view.put("gap", report.gap().toPlainString());
        view.put("internalTotal", report.internalTotal().toPlainString());
        view.put("externalTotal", report.externalTotal().toPlainString());
        view.put("healable", report.healable());
        view.put("manual", report.manual());
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (DiffType type : DiffType.values()) {
            counts.put(type.name(), report.count(type));
        }
        view.put("counts", counts);
        return view;
    }

    public synchronized Map<String, Object> heal() {
        Map<String, String> status = new LinkedHashMap<>();
        orderBySaga.forEach((saga, order) -> status.put(saga, world.status(order).name()));
        ReconciliationReport report = SettlementBench.reconciler()
                .reconcile(SettlementBench.internals(journal), SettlementBench.statements(world), status);
        Healer.Result result = new Healer(new HealingTarget() {
            @Override
            public void backfillEntry(DiffItem item) {
            }

            @Override
            public void applyBusinessStatus(DiffItem item) {
                String orderId = orderBySaga.get(item.sagaId());
                if (orderId != null && world.status(orderId) == World.OrderStatus.PENDING) {
                    world.tools().get("markPaid").call(Map.of("orderId", orderId), "heal:" + orderId);
                }
            }

            @Override
            public void closeIntent(DiffItem item) {
            }
        }).apply(report);

        Map<String, Object> view = new LinkedHashMap<>();
        view.put("healed", result.healed());
        view.put("manual", result.manual().stream().map(SessionService::diff).toList());
        return view;
    }

    private static Map<String, Object> diff(DiffItem item) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("type", item.type().name());
        m.put("label", item.type().label());
        m.put("sagaId", item.sagaId());
        m.put("stepId", item.stepId());
        m.put("internal", item.internalAmount().toPlainString());
        m.put("external", item.externalAmount().toPlainString());
        m.put("detail", item.detail());
        m.put("autoHealable", item.type().autoHealable());
        return m;
    }

    public synchronized List<Map<String, Object>> journal(int limit) {
        List<JournalEvent> events = journal.all();
        int from = Math.max(0, events.size() - limit);
        return events.subList(from, events.size()).stream()
                .map(SessionService::event).collect(Collectors.toList());
    }

    public synchronized Map<String, Object> world() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("orders", orderBySaga.entrySet().stream().map(e -> Map.of(
                "sagaId", e.getKey(), "orderId", e.getValue(),
                "status", world.status(e.getValue()).name())).toList());
        m.put("ledger", world.ledger().stream().map(t -> Map.of(
                "statementId", t.statementId(), "sagaId", t.sagaId(),
                "tool", t.tool(), "amount", t.amount().toPlainString(),
                "direction", t.debit() ? "DEBIT" : "CREDIT")).toList());
        m.put("calls", world.calls());
        m.put("journalSize", journal.size());
        return m;
    }

    public synchronized void reset() {
        world.reset();
        journal.clear();
        orderBySaga.clear();
        counter.set(0);
    }

    public static SagaOptions optionsFor(String config) {
        return switch (config) {
            case "C0" -> SagaOptions.bare();
            case "C1" -> SagaOptions.retryOnly();
            case "C2" -> SagaOptions.intentOnly();
            case "C3" -> SagaOptions.withCompensation();
            default -> SagaOptions.correct();
        };
    }

}
