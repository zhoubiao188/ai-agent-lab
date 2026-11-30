package com.example.settle;

import com.example.settle.journal.SagaJournal;
import com.example.settle.saga.SagaExecutor;
import com.example.settle.saga.SagaOptions;
import com.example.settle.saga.SagaOutcome;
import com.example.settle.saga.SagaState;
import com.example.settle.saga.SagaStep;
import com.example.settle.saga.SagaTool;
import com.example.settle.saga.StepStatus;
import com.example.settle.saga.ToolResult;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SagaExecutorTest {

    /** 一个会记住"谁被调过、按什么顺序"的假工具。 */
    private static final class FakeTool implements SagaTool {

        private final String name;
        private final List<String> calls;
        private final Map<String, ToolResult> scripted = new ConcurrentHashMap<>();

        private FakeTool(String name, List<String> calls) {
            this.name = name;
            this.calls = calls;
        }

        private FakeTool answer(String idemPrefix, ToolResult result) {
            scripted.put(idemPrefix, result);
            return this;
        }

        @Override
        public String name() {
            return name;
        }

        @Override
        public ToolResult call(Map<String, Object> args, String idempotencyKey) {
            calls.add(name + "@" + idempotencyKey);
            for (Map.Entry<String, ToolResult> e : scripted.entrySet()) {
                if (idempotencyKey.startsWith(e.getKey())) {
                    return e.getValue();
                }
            }
            return ToolResult.ok(Map.of("tool", name));
        }
    }

    private final List<String> calls = new CopyOnWriteArrayList<>();
    private final SagaJournal journal = new SagaJournal();

    private SagaExecutor executor(String... names) {
        Map<String, SagaTool> tools = new ConcurrentHashMap<>();
        for (String n : names) {
            tools.put(n, new FakeTool(n, calls));
        }
        return new SagaExecutor(tools, journal);
    }

    @Test
    void compensatesInReverseOrder() {
        SagaExecutor executor = executor("a", "b", "c", "undoA", "undoB");
        List<SagaStep> steps = List.of(
                SagaStep.reversible("S1", "a", Map.of("k", 1), "undoA", Map.of()),
                SagaStep.reversible("S2", "b", Map.of("k", 2), "undoB", Map.of()),
                SagaStep.reversible("S3", "c", Map.of("k", 3), "undoC", Map.of())
        );
        list(executor, "c").answer("SG-1:S3:", ToolResult.fatal("业务拒绝"));

        SagaOutcome outcome = executor.run("SG-1", steps, SagaOptions.correct());

        assertEquals(SagaState.COMPENSATED, outcome.state(), "S1/S2 都撤干净了");
        List<String> comps = calls.stream().filter(c -> c.startsWith("undo")).toList();
        assertEquals(2, comps.size());
        assertTrue(comps.get(0).startsWith("undoB"), "先撤 S2,实际: " + comps);
        assertTrue(comps.get(1).startsWith("undoA"), "再撤 S1,实际: " + comps);
    }

    @Test
    void missingCompensatorGoesToManual() {
        SagaExecutor executor = executor("a", "b");
        List<SagaStep> steps = List.of(
                // 成功了,但没人告诉系统怎么撤
                SagaStep.reversible("S1", "a", Map.of("k", 1), null, Map.of()),
                SagaStep.reversible("S2", "b", Map.of("k", 2), "undoB", Map.of())
        );
        list(executor, "b").answer("SG-9:S2:", ToolResult.fatal("业务拒绝"));

        SagaOutcome outcome = executor.run("SG-9", steps, SagaOptions.correct());

        assertEquals(SagaState.MANUAL_REQUIRED, outcome.state());
        assertTrue(outcome.manualTasks().stream().anyMatch(t -> t.startsWith("NO_COMPENSATOR")),
                "没声明补偿动作的步骤不能默认安全,要进人工");
    }

    @Test
    void stopsAtIrreversibleBoundary() {
        SagaExecutor executor = executor("create", "charge", "ship", "notify", "undoCreate", "refund");
        List<SagaStep> steps = List.of(
                SagaStep.reversible("S1", "create", Map.of("k", 1), "undoCreate", Map.of()),
                SagaStep.reversibleFunds("S2", "charge", Map.of("amount", "299.00"), "refund", Map.of()),
                SagaStep.irreversible("S3", "ship", Map.of("k", 3)),
                SagaStep.irreversible("S4", "notify", Map.of("k", 4))
        );
        // notify 明确失败
        ((FakeTool) executorTool(executor, "notify")).answer("SG-2:S4:", ToolResult.fatal("短信通道关闭"));

        SagaOutcome outcome = executor.run("SG-2", steps, SagaOptions.correct());

        assertEquals(SagaState.MANUAL_REQUIRED, outcome.state());
        assertFalse(calls.stream().anyMatch(c -> c.startsWith("refund")),
                "货已发,不能再退款:" + calls);
        assertTrue(outcome.manualTasks().get(0).startsWith("BOUNDARY"));
    }

    @Test
    void timeoutWaitsForReconcileInsteadOfCompensating() {
        SagaExecutor executor = executor("create", "charge", "undoCreate", "refund");
        list(executor, "charge").answer("SG-3:S2:", ToolResult.timeout("读超时"));

        SagaOutcome outcome = executor.run("SG-3", List.of(
                SagaStep.reversible("S1", "create", Map.of("k", 1), "undoCreate", Map.of()),
                SagaStep.reversibleFunds("S2", "charge", Map.of("amount", "299.00"), "refund", Map.of())
        ), SagaOptions.correct());

        assertEquals(SagaState.NEEDS_RECONCILE, outcome.state());
        assertFalse(calls.stream().anyMatch(c -> c.startsWith("refund")), "超时不能当失败去退款");
    }

    @Test
    void timeoutAsFailureDoesCompensate() {
        SagaExecutor executor = executor("charge", "refund");
        list(executor, "charge").answer("SG-4:S1:", ToolResult.timeout("读超时"));

        SagaOutcome outcome = executor.run("SG-4", List.of(
                SagaStep.reversibleFunds("S1", "charge", Map.of("amount", "299.00"), "refund", Map.of())
        ), SagaOptions.withCompensation());

        assertEquals(SagaState.COMPENSATED, outcome.state());
        assertTrue(calls.stream().anyMatch(c -> c.startsWith("refund")),
                "把超时当失败,就会对一笔可能成功的扣款发起退款");
    }

    @Test
    void compensationFailureGoesToDeadLetter() {
        SagaExecutor executor = executor("a", "b", "undoA", "undoB");
        list(executor, "undoA").answer("SG-5:cmp:S1", ToolResult.fatal("补偿接口 501"));
        list(executor, "b").answer("SG-5:S2:", ToolResult.fatal("业务拒绝"));

        SagaOutcome outcome = executor.run("SG-5", List.of(
                SagaStep.reversible("S1", "a", Map.of("k", 1), "undoA", Map.of()),
                SagaStep.reversible("S2", "b", Map.of("k", 2), "undoB", Map.of())
        ), SagaOptions.correct());

        assertEquals(SagaState.MANUAL_REQUIRED, outcome.state());
        assertEquals(StepStatus.FAILED, outcome.compensations().get(0).status());
        assertTrue(outcome.manualTasks().stream().anyMatch(t -> t.startsWith("COMPENSATION_FAILED")));
    }

    @Test
    void idempotencyKeyBindsArguments() {
        SagaStep a = SagaStep.reversibleFunds("S3", "charge", Map.of("amount", "299.00"), "refund", Map.of());
        SagaStep b = SagaStep.reversibleFunds("S3", "charge", Map.of("amount", "2990.00"), "refund", Map.of());

        String ka = SagaExecutor.forwardKey("SG-6", a);
        String kb = SagaExecutor.forwardKey("SG-6", b);

        assertFalse(ka.equals(kb), "金额不同必须得到不同的幂等键");
        assertTrue(ka.contains("SG-6:S3:"));
    }

    @Test
    void retriesOnlyRetryableErrors() {
        SagaExecutor executor = executor("a", "b");
        list(executor, "a").answer("SG-7:S1:", ToolResult.fatal("参数非法"));

        SagaOutcome outcome = executor.run("SG-7", List.of(
                SagaStep.reversible("S1", "a", Map.of("k", 1), "undoA", Map.of())
        ), new SagaOptions(true, 3, true, 3, false));

        assertEquals(1, outcome.forward().get(0).attempts(), "不可重试错误不该重试三次");
    }

    @Test
    void journalIsAppendOnly() {
        SagaExecutor executor = executor("a", "b");
        executor.run("SG-8", List.of(
                SagaStep.reversible("S1", "a", Map.of("k", 1), "undoA", Map.of()),
                SagaStep.reversible("S2", "b", Map.of("k", 2), "undoB", Map.of())
        ), SagaOptions.correct());

        List<Long> seqs = new ArrayList<>();
        journal.all().forEach(e -> seqs.add(e.seq()));
        for (int i = 1; i < seqs.size(); i++) {
            assertTrue(seqs.get(i) > seqs.get(i - 1), "seq 必须单调递增");
        }
    }

    private static SagaTool executorTool(SagaExecutor executor, String name) {
        try {
            var field = SagaExecutor.class.getDeclaredField("tools");
            field.setAccessible(true);
            @SuppressWarnings("unchecked")
            Map<String, SagaTool> tools = (Map<String, SagaTool>) field.get(executor);
            return tools.get(name);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static FakeTool list(SagaExecutor executor, String name) {
        return (FakeTool) executorTool(executor, name);
    }
}
