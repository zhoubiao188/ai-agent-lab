package com.example.guard.policy;

/**
 * 策略结论。三种而不是两种:ALLOW / REQUIRE_APPROVAL / DENY。
 *
 * <p>少了 DENY,所有"不该做"的事都会退化成"等人工点一下",
 * 审批队列会被正常业务里绝不该发生的调用淹没,人就开始无脑点通过。
 * 少了 REQUIRE_APPROVAL,所有"可能要人看一眼"的事都会退化成直接拒绝,
 * Agent 的能力会被砍到只能查东西。
 */
public enum PolicyVerdict {
    ALLOW,
    REQUIRE_APPROVAL,
    DENY
}
