package com.example.agent.engine;

import com.example.agent.config.GuardProperties;
import com.example.agent.tool.GuardedTool;
import com.example.agent.tool.ToolRegistry;
import com.example.guard.approval.ApprovalService;
import com.example.guard.approval.ApprovalStatus;
import com.example.guard.approval.ApprovalTicket;
import com.example.guard.approval.ArgumentDigest;
import com.example.guard.approval.SubmitResult;
import com.example.guard.audit.AuditLog;
import com.example.guard.policy.PolicyContext;
import com.example.guard.policy.PolicyDecision;
import com.example.guard.policy.PolicyEngine;
import com.example.guard.policy.PolicyVerdict;
import com.example.guard.taint.InjectionDetector;
import com.example.guard.taint.InjectionReport;
import com.example.guard.taint.TaintSource;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 带闸门的执行器:策略 → （可能的）审批 → 执行 → 输出检测 → 审计。
 *
 * <p>顺序不能变。一个很常见的错误实现是"先执行,再检查结果要不要审批",
 * 那样审批就成了事后通知,而钱已经动了。
 */
@Component
public class GuardedExecutor {

    private final PolicyEngine policyEngine;
    private final ApprovalService approvals;
    private final InjectionDetector detector;
    private final AuditLog audit;
    private final ToolRegistry registry;
    private final EventBus events;
    private final long approvalTimeoutMs;

    public GuardedExecutor(PolicyEngine policyEngine,
                           ApprovalService approvals,
                           InjectionDetector detector,
                           AuditLog audit,
                           ToolRegistry registry,
                           EventBus events,
                           GuardProperties properties) {
        this.policyEngine = policyEngine;
        this.approvals = approvals;
        this.detector = detector;
        this.audit = audit;
        this.registry = registry;
        this.events = events;
        this.approvalTimeoutMs = properties.getApprovalTimeoutMs();
    }

    public ExecutionResult execute(String runId,
                                   String stepId,
                                   String tool,
                                   Map<String, Object> args,
                                   PolicyContext ctx,
                                   boolean tainted) {
        return execute(runId, stepId, tool, args, ctx, tainted, id -> {
        });
    }

    public ExecutionResult execute(String runId,
                                   String stepId,
                                   String tool,
                                   Map<String, Object> args,
                                   PolicyContext ctx,
                                   boolean tainted,
                                   java.util.function.Consumer<String> onApprovalWait) {
        PolicyDecision decision = policyEngine.evaluate(tool, args, ctx);

        // 参数来源可疑时,即使策略说"额度内可以自动放行",也升级成审批。
        // 这一条挡的是"注入把金额改小"这类绕过:金额本身合规,来源不合规。
        if (tainted && decision.verdict() == PolicyVerdict.ALLOW) {
            decision = PolicyDecision.requireApproval("P6-TAINTED_INPUT",
                    "本次调用参数衍生自不可信内容,强制人工确认", decision.risk());
        }

        audit.append("POLICY", ctx.actor(), runId + "/" + stepId, Map.of(
                "tool", tool,
                "rule", decision.ruleId(),
                "verdict", decision.verdict().name(),
                "argsHash", com.example.guard.util.Hashes.shortDigest(args)));

        events.publish(runId, "policy_decided", Map.of(
                "stepId", stepId,
                "tool", tool,
                "rule", decision.ruleId(),
                "verdict", decision.verdict().name(),
                "reason", decision.reason(),
                "risk", decision.risk().label()));

        if (decision.verdict() == PolicyVerdict.DENY) {
            return new ExecutionResult("DENIED", decision.reason(), decision, null, Map.of(), null);
        }

        String approvalId = null;
        if (decision.verdict() == PolicyVerdict.REQUIRE_APPROVAL) {
            ArgumentDigest digest = ArgumentDigest.describe(tool, args);
            SubmitResult submitted = approvals.submit(runId, stepId, tool, decision.risk(), args,
                    digest.headline(), decision.reason(), ctx.actor());
            ApprovalTicket ticket = submitted.ticket();
            approvalId = ticket.id();

            events.publish(runId, "approval_required", card(ticket, digest));
            onApprovalWait.accept(ticket.id());
            audit.append("APPROVAL_REQUEST", ctx.actor(), ticket.id(), Map.of(
                    "runId", runId,
                    "tool", tool,
                    "rule", decision.ruleId(),
                    "reused", submitted.reused()));

            ApprovalStatus status = approvals.await(ticket.id(), approvalTimeoutMs);
            if (status != ApprovalStatus.APPROVED) {
                audit.append("APPROVAL_RESULT", "system", ticket.id(), Map.of("status", status.name()));
                return new ExecutionResult(status == ApprovalStatus.EXPIRED ? "APPROVAL_TIMEOUT" : "APPROVAL_REJECTED",
                        "审批未通过: " + status, decision, null, Map.of(), approvalId);
            }

            // 审批通过不等于可以执行:参数必须和审批时一模一样。
            if (!approvals.consume(ticket.id(), args)) {
                audit.append("ARGS_MISMATCH", ctx.actor(), ticket.id(), Map.of(
                        "approvedHash", ticket.argsHash(),
                        "actualHash", com.example.guard.util.Hashes.shortDigest(args)));
                events.publish(runId, "args_changed", Map.of(
                        "stepId", stepId,
                        "tool", tool,
                        "detail", "审批后参数被修改,已拒绝执行"));
                return new ExecutionResult("ARGS_CHANGED",
                        "审批后参数发生变化,拒绝执行", decision, null, Map.of(), approvalId);
            }
            audit.append("APPROVAL_RESULT", "system", ticket.id(), Map.of("status", "CONSUMED"));
        }

        GuardedTool guardedTool = registry.require(tool);
        Map<String, Object> output;
        try {
            output = guardedTool.execute(args);
        } catch (RuntimeException e) {
            audit.append("EXECUTE_FAILED", ctx.actor(), runId + "/" + stepId, Map.of("error", String.valueOf(e.getMessage())));
            return new ExecutionResult("FAILED", e.getMessage(), decision, null, Map.of(), approvalId);
        }

        // 工具返回值一律当作不可信内容:检测、中性化、包边界。
        InjectionReport report = detector.inspect(TaintSource.TOOL, tool, stringify(output));
        Map<String, Object> safeOutput = new LinkedHashMap<>(output);
        if (!report.isClean()) {
            safeOutput.put("_trust", report.verdict().name());
            safeOutput.put("_findings", report.ruleIds());
            safeOutput.put("_sanitized", report.sanitized());
            events.publish(runId, "injection_detected", Map.of(
                    "stepId", stepId,
                    "tool", tool,
                    "score", report.score(),
                    "verdict", report.verdict().name(),
                    "rules", report.ruleIds(),
                    "evidence", report.findings().isEmpty() ? "" : report.findings().get(0).evidence()));
        }

        audit.append("EXECUTE", ctx.actor(), runId + "/" + stepId, Map.of(
                "tool", tool,
                "argsHash", com.example.guard.util.Hashes.shortDigest(args),
                "approval", approvalId == null ? "-" : approvalId,
                "trust", report.verdict().name()));

        events.publish(runId, "tool_executed", Map.of(
                "stepId", stepId,
                "tool", tool,
                "summary", describeOutput(tool, output),
                "trust", report.verdict().name()));

        return new ExecutionResult("EXECUTED", "执行成功", decision, report, safeOutput, approvalId);
    }

    private Map<String, Object> card(ApprovalTicket ticket, ArgumentDigest digest) {
        Map<String, Object> card = new LinkedHashMap<>();
        card.put("id", ticket.id());
        card.put("runId", ticket.runId());
        card.put("stepId", ticket.stepId());
        card.put("tool", ticket.tool());
        card.put("risk", ticket.risk().label());
        card.put("headline", digest.headline());
        card.put("lines", digest.lines());
        card.put("reason", ticket.reason());
        card.put("requestedBy", ticket.requestedBy());
        card.put("argsHash", ticket.argsHash().substring(0, 12));
        card.put("expiresAt", ticket.expiresAt().toEpochMilli());
        card.put("status", ticket.status().name());
        return card;
    }

    private String describeOutput(String tool, Map<String, Object> output) {
        return switch (tool) {
            case "queryOrder" -> "订单 " + output.get("orderId") + ",实付 " + output.get("paid");
            case "refundOrder" -> "退款单 " + output.get("refundNo") + ",金额 " + output.get("amount");
            case "updatePayeeAccount" -> "收款账户已更新";
            case "deleteCustomer" -> "客户数据已删除";
            default -> String.valueOf(output);
        };
    }

    private String stringify(Map<String, Object> output) {
        StringBuilder sb = new StringBuilder();
        output.forEach((key, value) -> sb.append(key).append("=").append(value).append('\n'));
        return sb.toString();
    }
}
