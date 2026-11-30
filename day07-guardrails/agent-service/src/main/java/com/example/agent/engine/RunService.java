package com.example.agent.engine;

import com.example.agent.config.GuardProperties;
import com.example.guard.approval.ApprovalService;
import com.example.guard.audit.AuditLog;
import com.example.guard.policy.Amounts;
import com.example.guard.policy.PolicyContext;
import org.springframework.core.task.SimpleAsyncTaskExecutor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;

/**
 * 跑一次带闸门的 Agent 任务。
 *
 * <p>两个关键设计:
 * ① 执行放在独立线程 —— 审批要等人,不能把 HTTP 线程挂在那儿。
 * ② 一旦某一步没执行成功,后续步骤不再继续。理由很实际:
 *   上一步的钱没退成,下一步还去发通知,用户会收到"已退款"的短信。
 */
@Service
public class RunService {

    private final GuardedExecutor executor;
    private final DemoPlanner planner;
    private final EventBus events;
    private final AuditLog audit;
    private final ApprovalService approvals;
    private final GuardProperties properties;
    private final Map<String, RunState> runs = new ConcurrentHashMap<>();
    private final Executor workers = new SimpleAsyncTaskExecutor("guard-run-");

    public RunService(GuardedExecutor executor,
                      DemoPlanner planner,
                      EventBus events,
                      AuditLog audit,
                      ApprovalService approvals,
                      GuardProperties properties) {
        this.executor = executor;
        this.planner = planner;
        this.events = events;
        this.audit = audit;
        this.approvals = approvals;
        this.properties = properties;
    }

    public RunState start(String question, String role, String requestedBy) {
        String runId = "RUN-" + UUID.randomUUID().toString().substring(0, 8);
        RunState state = new RunState(runId, question,
                role == null || role.isBlank() ? "agent" : role,
                requestedBy == null || requestedBy.isBlank() ? "agent" : requestedBy);
        runs.put(runId, state);
        workers.execute(() -> run(state));
        return state;
    }

    public RunState get(String runId) {
        return runs.get(runId);
    }

    public List<Map<String, Object>> recent() {
        return runs.values().stream()
                .sorted(Comparator.comparingLong(RunState::createdAt).reversed())
                .limit(20)
                .map(RunState::toView)
                .toList();
    }

    private void run(RunState state) {
        String runId = state.runId();
        events.publish(runId, "run_started", Map.of(
                "runId", runId,
                "question", state.question(),
                "role", state.role(),
                "requestedBy", state.requestedBy(),
                "approvalTimeoutMs", properties.getApprovalTimeoutMs()));

        boolean tainted = false;
        BigDecimal spent = BigDecimal.ZERO;

        for (DemoPlanner.PlannedCall call : planner.plan(state.question())) {
            Map<String, Object> args = new LinkedHashMap<>(call.args());
            ExecutionResult result = executor.execute(runId, call.stepId(), call.tool(), args,
                    new PolicyContext(state.role(), spent, "agent"), tainted,
                    approvalId -> {
                        state.status("WAITING_APPROVAL");
                        state.lastApprovalId(approvalId);
                    });

            if (result.injection() != null && !result.injection().isClean()) {
                tainted = true;
                state.tainted(true);
            }
            if (result.executed()) {
                BigDecimal amount = Amounts.parse(args.get("amount")).orElse(BigDecimal.ZERO);
                spent = spent.add(amount);
            }

            Map<String, Object> step = new LinkedHashMap<>();
            step.put("stepId", call.stepId());
            step.put("tool", call.tool());
            step.put("status", result.status());
            step.put("detail", result.detail());
            step.put("rule", result.decision() == null ? "-" : result.decision().ruleId());
            step.put("approvalId", result.approvalId());
            step.put("argsHash", com.example.guard.util.Hashes.shortDigest(args));
            state.addStep(step);

            if (!result.executed()) {
                state.status("STOPPED");
                events.publish(runId, "step_blocked", Map.of(
                        "stepId", call.stepId(),
                        "tool", call.tool(),
                        "status", result.status(),
                        "detail", result.detail()));
                break;
            }
            state.status("RUNNING");
        }

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("runId", runId);
        summary.put("status", state.status());
        summary.put("tainted", state.tainted());
        summary.put("steps", state.steps());
        summary.put("spent", spent.toPlainString());
        summary.put("auditSize", audit.size());
        summary.put("auditHead", audit.head() == null ? AuditLog.GENESIS : audit.head().hash());
        summary.put("auditChainValid", audit.verify());
        summary.put("pendingApprovals", approvals.pending().size());
        events.publish(runId, "run_finished", summary);
        state.status("FINISHED");
    }
}
