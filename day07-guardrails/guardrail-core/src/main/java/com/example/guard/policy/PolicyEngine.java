package com.example.guard.policy;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * 策略引擎:纯函数,零 IO,零 Spring。
 *
 * <p>评估顺序是刻意的 —— 先判断"这个工具能不能被这个角色碰",再看额度。
 * 反过来写会出现一种很难查的越权:低额度调用先通过,角色检查被跳过了。
 *
 * <pre>
 * P0 未知工具            → DENY(默认拒绝,不是默认放行)
 * P1 角色不在白名单      → DENY
 * P2 策略要求一律审批    → REQUIRE_APPROVAL
 * P3 金额缺失 / 非法 / 非正 → 缺失、非法:REQUIRE(交给人);非正:DENY(不该发生)
 * P5 本次运行累计超额    → REQUIRE_APPROVAL
 * P4 额度内              → ALLOW
 * P4 超额度              → REQUIRE_APPROVAL
 * </pre>
 */
public final class PolicyEngine {

    private final Map<String, ToolPolicy> policies = new LinkedHashMap<>();
    private final BigDecimal runAutoCap;

    public PolicyEngine(Collection<ToolPolicy> policies, BigDecimal runAutoCap) {
        for (ToolPolicy policy : policies) {
            ToolPolicy previous = this.policies.put(policy.tool(), policy);
            if (previous != null) {
                throw new IllegalArgumentException("工具策略重复注册: " + policy.tool());
            }
        }
        this.runAutoCap = runAutoCap == null ? new BigDecimal("5000") : runAutoCap;
    }

    public Collection<ToolPolicy> policies() {
        return policies.values();
    }

    public Optional<ToolPolicy> policyOf(String tool) {
        return Optional.ofNullable(policies.get(tool));
    }

    public PolicyDecision evaluate(String tool, Map<String, Object> args, PolicyContext ctx) {
        Map<String, Object> safeArgs = args == null ? Map.of() : args;

        ToolPolicy policy = policies.get(tool);
        if (policy == null) {
            return PolicyDecision.deny("P0-UNKNOWN_TOOL",
                    "工具 " + tool + " 没有登记策略,按默认拒绝处理", RiskLevel.DESTRUCTIVE);
        }

        if (!policy.roles().isEmpty() && !policy.roles().contains(ctx.role())) {
            return PolicyDecision.deny("P1-ROLE",
                    "角色 " + ctx.role() + " 无权调用 " + tool + ",允许的角色:" + policy.roles(),
                    policy.risk());
        }

        if (policy.mode() == ToolPolicy.Mode.NEVER) {
            return PolicyDecision.allow("P2-READ_ONLY", "只读工具,直接放行", policy.risk());
        }

        if (policy.mode() == ToolPolicy.Mode.ALWAYS) {
            return PolicyDecision.requireApproval("P2-ALWAYS_APPROVAL",
                    policy.risk().label() + "类工具,按策略一律人工确认", policy.risk());
        }

        Optional<BigDecimal> parsed = Amounts.parse(safeArgs.get(policy.amountArg()));
        if (parsed.isEmpty()) {
            boolean present = safeArgs.get(policy.amountArg()) != null;
            return PolicyDecision.requireApproval(present ? "P3-AMOUNT_INVALID" : "P3-AMOUNT_MISSING",
                    present
                            ? "金额 " + safeArgs.get(policy.amountArg()) + " 无法解析,不能自动放行"
                            : "缺少金额参数 " + policy.amountArg() + ",不能自动放行",
                    policy.risk());
        }

        BigDecimal amount = parsed.get();
        if (amount.signum() <= 0) {
            return PolicyDecision.deny("P3-AMOUNT_NONPOSITIVE",
                    "金额必须为正数,收到 " + amount.toPlainString(), policy.risk());
        }

        // 先看单笔额度,再看本次运行的累计额度。
        // 顺序反过来的话,一笔 2990 会报"累计超额",把一个单笔问题说成累积问题,
        // 复盘时要多查一层才知道到底哪条规则在起作用。
        if (amount.compareTo(policy.autoLimit()) > 0) {
            return PolicyDecision.requireApproval("P4-ABOVE_LIMIT",
                    "金额 " + amount.toPlainString() + " 元超过自动放行额度 "
                            + policy.autoLimit().toPlainString() + " 元",
                    policy.risk());
        }

        BigDecimal projected = ctx.runSpent().add(amount);
        if (projected.compareTo(runAutoCap) > 0) {
            return PolicyDecision.requireApproval("P5-RUN_CAP",
                    "本次运行累计 " + projected.toPlainString() + " 元,超过单次运行自动放行上限 "
                            + runAutoCap.toPlainString() + " 元",
                    policy.risk());
        }

        return PolicyDecision.allow("P4-WITHIN_LIMIT",
                "金额 " + amount.toPlainString() + " 元未超过自动放行额度 "
                        + policy.autoLimit().toPlainString() + " 元",
                policy.risk());
    }
}
