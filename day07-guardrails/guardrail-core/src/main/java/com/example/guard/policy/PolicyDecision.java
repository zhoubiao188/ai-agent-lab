package com.example.guard.policy;

/**
 * 策略结论 + 命中的规则编号 + 人话理由。
 *
 * <p>规则编号不是装饰。值班的人看到"被拦了"时,第一句要问的是"哪条规则拦的",
 * 第二句是"这条规则合理吗"。没有编号,这两个问题都只能靠猜。
 */
public record PolicyDecision(PolicyVerdict verdict, String ruleId, String reason, RiskLevel risk) {

    public static PolicyDecision allow(String ruleId, String reason, RiskLevel risk) {
        return new PolicyDecision(PolicyVerdict.ALLOW, ruleId, reason, risk);
    }

    public static PolicyDecision requireApproval(String ruleId, String reason, RiskLevel risk) {
        return new PolicyDecision(PolicyVerdict.REQUIRE_APPROVAL, ruleId, reason, risk);
    }

    public static PolicyDecision deny(String ruleId, String reason, RiskLevel risk) {
        return new PolicyDecision(PolicyVerdict.DENY, ruleId, reason, risk);
    }

    public boolean allowed() {
        return verdict == PolicyVerdict.ALLOW;
    }

    public boolean needsApproval() {
        return verdict == PolicyVerdict.REQUIRE_APPROVAL;
    }
}
