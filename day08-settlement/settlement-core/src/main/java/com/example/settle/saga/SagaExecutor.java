package com.example.settle.saga;

import com.example.settle.journal.EventType;
import com.example.settle.journal.SagaJournal;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 编排器。它只做四件事:按顺序推进、失败逆序补偿、撞到不可逆就停、超时挂起。
 *
 * <p>它不做的事同样重要:不猜"超时到底成没成"、不重试不可重试的错误、
 * 不把补偿失败当成"已经补偿过"。
 */
public final class SagaExecutor {

    private final Map<String, SagaTool> tools;
    private final SagaJournal journal;

    public SagaExecutor(Map<String, SagaTool> tools, SagaJournal journal) {
        this.tools = new LinkedHashMap<>(tools);
        this.journal = journal;
    }

    public SagaOutcome run(String sagaId, List<SagaStep> steps, SagaOptions opts) {
        long startedAt = System.currentTimeMillis();
        Tally tally = new Tally();
        List<StepOutcome> forward = new ArrayList<>();
        List<StepOutcome> compensations = new ArrayList<>();
        List<String> manual = new ArrayList<>();
        Deque<Done> succeeded = new ArrayDeque<>();

        journal.append(sagaId, "-", EventType.SAGA_STARTED, "-", null, Map.of(), Map.of(),
                "步骤数 " + steps.size());

        for (SagaStep step : steps) {
            String idemKey = forwardKey(sagaId, step);
            if (opts.writeAheadIntent()) {
                journal.append(sagaId, step.stepId(), EventType.INTENT, step.tool(), idemKey,
                        step.args(), Map.of(), "写前意图");
            }

            Attempt attempt = attempt(step.tool(), step.args(), idemKey, opts.maxAttempts());
            tally.calls += attempt.attempts;
            StepOutcome outcome = new StepOutcome(step.stepId(), step.tool(), attempt.status,
                    attempt.attempts, attempt.elapsedMillis, idemKey, attempt.message);
            forward.add(outcome);

            switch (outcome.status()) {
                case SUCCEEDED -> {
                    journal.append(sagaId, step.stepId(), EventType.STEP_SUCCEEDED, step.tool(),
                            idemKey, step.args(), attempt.payload, "");
                    succeeded.push(new Done(step, attempt.payload));
                }
                case UNCERTAIN -> {
                    journal.append(sagaId, step.stepId(), EventType.STEP_UNCERTAIN, step.tool(),
                            idemKey, step.args(), Map.of(), attempt.message);
                    if (opts.timeoutAsFailure()) {
                        // 危险开关:把"不知道"当成"没做",接着就去补偿。
                        // 如果对方其实做了,这次补偿就是多打一笔钱。
                        // 注意这里必须先把它当"已执行"压进补偿栈,否则连补偿都不会发生 ——
                        // 真实系统正是这么干的:不确定就把这一步也撤了。
                        succeeded.push(new Done(step, Map.of()));
                        if (opts.compensate()) {
                            compensate(sagaId, succeeded, opts, tally, compensations, manual);
                        }
                        journal.append(sagaId, step.stepId(),
                                opts.compensate() ? EventType.SAGA_COMPENSATED : EventType.SAGA_ABORTED,
                                step.tool(), null, Map.of(), Map.of(), "超时当失败,已回滚");
                        return new SagaOutcome(sagaId,
                                manual.isEmpty() ? SagaState.COMPENSATED : SagaState.MANUAL_REQUIRED,
                                forward, compensations, manual, tally.calls,
                                System.currentTimeMillis() - startedAt,
                                "步骤 " + step.stepId() + " 超时,按失败处理并回滚");
                    }
                    journal.append(sagaId, step.stepId(), EventType.SAGA_NEEDS_RECONCILE, step.tool(),
                            idemKey, step.args(), Map.of(), "超时挂起,等对账");
                    return new SagaOutcome(sagaId, SagaState.NEEDS_RECONCILE, forward, compensations,
                            manual, tally.calls, System.currentTimeMillis() - startedAt,
                            "步骤 " + step.stepId() + " 结果不确定,不回滚,交对账");
                }
                default -> {
                    journal.append(sagaId, step.stepId(), EventType.STEP_FAILED, step.tool(),
                            idemKey, step.args(), Map.of(), attempt.message);
                    // 没有补偿能力的配置,连"人工队列"都不存在 —— 问题就沉在水下
                    if (opts.compensate()) {
                        compensate(sagaId, succeeded, opts, tally, compensations, manual);
                    }
                    boolean blocked = manual.stream().anyMatch(m -> m.startsWith("BOUNDARY"));
                    journal.append(sagaId, step.stepId(),
                            blocked ? EventType.IRREVERSIBLE_BOUNDARY
                                    : (opts.compensate() ? EventType.SAGA_COMPENSATED
                                    : EventType.SAGA_ABORTED),
                            step.tool(), null, Map.of(), Map.of(), attempt.message);
                    return new SagaOutcome(sagaId,
                            manual.isEmpty() ? SagaState.COMPENSATED : SagaState.MANUAL_REQUIRED,
                            forward, compensations, manual, tally.calls,
                            System.currentTimeMillis() - startedAt,
                            "步骤 " + step.stepId() + " 失败(" + attempt.message + ")");
                }
            }
        }

        journal.append(sagaId, "-", EventType.SAGA_COMMITTED, "-", null, Map.of(), Map.of(), "");
        return new SagaOutcome(sagaId, SagaState.COMMITTED, forward, compensations, manual,
                tally.calls, System.currentTimeMillis() - startedAt, "全部成功");
    }

    /**
     * 逆序补偿。撞到不可逆步骤立刻停 —— 后面的动作已经对外发生过,
     * 再往回改只会让账更乱。
     */
    private List<String> compensate(String sagaId, Deque<Done> succeeded, SagaOptions opts,
                                    Tally tally, List<StepOutcome> compensations,
                                    List<String> manual) {
        while (!succeeded.isEmpty()) {
            Done done = succeeded.pop();
            SagaStep step = done.step;

            if (step.kind() == StepKind.IRREVERSIBLE) {
                String task = "BOUNDARY:" + sagaId + ":" + step.stepId()
                        + " 已不可逆完成,之后的步骤保留,需人工收尾";
                journal.append(sagaId, step.stepId(), EventType.MANUAL_TASK, step.tool(), null,
                        step.args(), Map.of(), task);
                manual.add(task);
                return manual;
            }
            if (!opts.compensate() || !step.compensable()) {
                if (opts.compensate()) {
                    String task = "NO_COMPENSATOR:" + sagaId + ":" + step.stepId();
                    journal.append(sagaId, step.stepId(), EventType.MANUAL_TASK, step.tool(), null,
                            step.args(), Map.of(), task);
                    manual.add(task);
                }
                continue;
            }

            String compKey = sagaId + ":cmp:" + step.stepId() + ":"
                    + Hashes.digestOf(step.compensationArgsWith(done.payload));
            Attempt attempt = attempt(step.compensationTool(),
                    step.compensationArgsWith(done.payload), compKey,
                    Math.max(1, opts.maxCompensationAttempts()));
            tally.calls += attempt.attempts;

            if (attempt.result.ok()) {
                journal.append(sagaId, step.stepId(), EventType.COMPENSATION_SUCCEEDED,
                        step.compensationTool(), compKey, step.args(), attempt.payload, "");
                compensations.add(new StepOutcome(step.stepId(), step.compensationTool(),
                        StepStatus.SUCCEEDED, attempt.attempts, attempt.elapsedMillis, compKey, ""));
            } else {
                // 补偿失败不是"没补偿过",是"补偿没成功"。两者混为一谈就等于丢账。
                String task = "COMPENSATION_FAILED:" + sagaId + ":" + step.stepId()
                        + "(" + step.compensationTool() + ") " + attempt.message;
                journal.append(sagaId, step.stepId(), EventType.COMPENSATION_FAILED,
                        step.compensationTool(), compKey, step.args(), Map.of(), attempt.message);
                journal.append(sagaId, step.stepId(), EventType.MANUAL_TASK, step.compensationTool(),
                        compKey, step.args(), Map.of(), task);
                manual.add(task);
                compensations.add(new StepOutcome(step.stepId(), step.compensationTool(),
                        StepStatus.FAILED, attempt.attempts, attempt.elapsedMillis, compKey,
                        attempt.message));
            }
        }
        return manual;
    }

    private Attempt attempt(String toolName, Map<String, Object> args, String idemKey,
                            int maxAttempts) {
        long t0 = System.currentTimeMillis();
        SagaTool tool = tools.get(toolName);
        if (tool == null) {
            return new Attempt(ToolResult.fatal("未注册工具 " + toolName), 1, Map.of(),
                    System.currentTimeMillis() - t0);
        }
        ToolResult last = null;
        int n = 0;
        while (n < Math.max(1, maxAttempts)) {
            n++;
            last = tool.call(args, idemKey);
            if (last.state() == ToolResult.State.OK) {
                return new Attempt(last, n, last.payload(), System.currentTimeMillis() - t0);
            }
            // 超时和不可重试错误都不重试:前者重试等于赌,后者重试是白花
            if (last.state() == ToolResult.State.TIMEOUT
                    || last.state() == ToolResult.State.FATAL_ERROR) {
                return new Attempt(last, n, Map.of(), System.currentTimeMillis() - t0);
            }
        }
        return new Attempt(last == null ? ToolResult.retryable("未调用") : last, n, Map.of(),
                System.currentTimeMillis() - t0);
    }

    public static String forwardKey(String sagaId, SagaStep step) {
        return sagaId + ":" + step.stepId() + ":" + Hashes.digestOf(step.args());
    }

    private static final class Done {
        private final SagaStep step;
        private final Map<String, Object> payload;

        private Done(SagaStep step, Map<String, Object> payload) {
            this.step = step;
            this.payload = payload == null ? Map.of() : payload;
        }
    }

    private static final class Attempt {
        private final ToolResult result;
        private final int attempts;
        private final Map<String, Object> payload;
        private final long elapsedMillis;
        private final StepStatus status;
        private final String message;

        private Attempt(ToolResult result, int attempts, Map<String, Object> payload,
                        long elapsedMillis) {
            this.result = result;
            this.attempts = attempts;
            this.payload = payload == null ? Map.of() : payload;
            this.elapsedMillis = elapsedMillis;
            this.message = result.message() == null ? "" : result.message();
            this.status = switch (result.state()) {
                case OK -> StepStatus.SUCCEEDED;
                case TIMEOUT -> StepStatus.UNCERTAIN;
                case RETRYABLE_ERROR, FATAL_ERROR -> StepStatus.FAILED;
            };
        }
    }

    private static final class Tally {
        private int calls;
    }
}
