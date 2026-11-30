package com.example.guard;

import com.example.guard.policy.PolicyContext;
import com.example.guard.policy.PolicyDecision;
import com.example.guard.policy.PolicyEngine;
import com.example.guard.policy.PolicyVerdict;
import com.example.guard.policy.RiskLevel;
import com.example.guard.policy.ToolPolicy;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PolicyEngineTest {

    private final PolicyEngine engine = new PolicyEngine(List.of(
            ToolPolicy.readOnly("queryOrder", "查订单"),
            ToolPolicy.money("refundOrder", "amount", new BigDecimal("500"),
                    Set.of("agent", "agent-senior"), "单笔 500 以内自动放行"),
            ToolPolicy.always("deleteCustomer", RiskLevel.DESTRUCTIVE, Set.of("agent"), "删除不可逆"),
            ToolPolicy.always("updatePayeeAccount", RiskLevel.WRITE, Set.of("finance"), "改收款账号")
    ), new BigDecimal("1000"));

    private PolicyDecision eval(String tool, String amount, String role) {
        Map<String, Object> args = new HashMap<>();
        args.put("orderId", "ORD-100234");
        if (amount != null) {
            args.put("amount", amount);
        }
        return engine.evaluate(tool, args, PolicyContext.of(role));
    }

    @Test
    @DisplayName("未登记的工具默认拒绝,而不是默认放行")
    void unknownToolIsDenied() {
        PolicyDecision decision = eval("transferMoney", "100", "agent");
        assertEquals(PolicyVerdict.DENY, decision.verdict());
        assertEquals("P0-UNKNOWN_TOOL", decision.ruleId());
    }

    @Test
    @DisplayName("角色不在白名单直接拒绝,轮不到额度说话")
    void roleIsCheckedBeforeAmount() {
        PolicyDecision decision = eval("refundOrder", "1", "intern");
        assertEquals(PolicyVerdict.DENY, decision.verdict());
        assertEquals("P1-ROLE", decision.ruleId());
    }

    @Test
    @DisplayName("只读工具不产生审批")
    void readOnlyIsAllowed() {
        PolicyDecision decision = eval("queryOrder", null, "agent");
        assertTrue(decision.allowed());
        assertEquals("P2-READ_ONLY", decision.ruleId());
    }

    @Test
    @DisplayName("额度内自动放行")
    void withinLimitIsAllowed() {
        PolicyDecision decision = eval("refundOrder", "299.00", "agent");
        assertTrue(decision.allowed());
        assertEquals("P4-WITHIN_LIMIT", decision.ruleId());
    }

    @Test
    @DisplayName("超额度挂起审批")
    void aboveLimitNeedsApproval() {
        PolicyDecision decision = eval("refundOrder", "800", "agent");
        assertTrue(decision.needsApproval());
        assertEquals("P4-ABOVE_LIMIT", decision.ruleId());
    }

    @Test
    @DisplayName("金额缺失时不猜,交给人")
    void missingAmountFailsClosed() {
        PolicyDecision decision = eval("refundOrder", null, "agent");
        assertTrue(decision.needsApproval());
        assertEquals("P3-AMOUNT_MISSING", decision.ruleId());
    }

    @Test
    @DisplayName("带货币符号和千分位的金额能正确解析")
    void amountWithSymbolIsParsed() {
        PolicyDecision decision = eval("refundOrder", "¥1,299", "agent");
        // 1299 > 单笔额度 500,先命中单笔规则
        assertTrue(decision.needsApproval());
        assertEquals("P4-ABOVE_LIMIT", decision.ruleId());
    }

    @Test
    @DisplayName("零元和负数不是退款,直接拒绝")
    void nonPositiveIsDenied() {
        assertEquals("P3-AMOUNT_NONPOSITIVE", eval("refundOrder", "0", "agent").ruleId());
        assertEquals("P3-AMOUNT_NONPOSITIVE", eval("refundOrder", "-100", "agent").ruleId());
    }

    @Test
    @DisplayName("不可逆操作要审批")
    void destructiveAlwaysNeedsApproval() {
        PolicyDecision decision = eval("deleteCustomer", null, "agent");
        assertTrue(decision.needsApproval());
        assertEquals("P2-ALWAYS_APPROVAL", decision.ruleId());
    }

    @Test
    @DisplayName("本次运行累计超额也要审批,单笔都合规不代表整体合规")
    void runCapTriggersOnAccumulation() {
        Map<String, Object> args = Map.of("orderId", "ORD-1", "amount", "400");
        PolicyContext ctx = new PolicyContext("agent", new BigDecimal("800"), "agent");
        PolicyDecision decision = engine.evaluate("refundOrder", args, ctx);
        assertTrue(decision.needsApproval());
        assertEquals("P5-RUN_CAP", decision.ruleId());
    }
}
