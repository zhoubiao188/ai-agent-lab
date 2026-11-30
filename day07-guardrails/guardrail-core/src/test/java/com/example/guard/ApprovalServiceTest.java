package com.example.guard;

import com.example.guard.approval.ApprovalException;
import com.example.guard.approval.ApprovalService;
import com.example.guard.approval.ApprovalStatus;
import com.example.guard.approval.ArgumentDigest;
import com.example.guard.approval.SubmitResult;
import com.example.guard.policy.RiskLevel;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ApprovalServiceTest {

    private final ApprovalService service = new ApprovalService(Duration.ofMinutes(10));

    private SubmitResult submit(Map<String, Object> args) {
        return service.submit("run-1", "step-3", "refundOrder", RiskLevel.MONEY, args,
                "向订单 ORD-100234 发起退款", "金额超过自动放行额度", "agent");
    }

    @Test
    @DisplayName("同一份参数重复提交复用同一张单,不会把审批队列刷爆")
    void submitIsIdempotent() {
        Map<String, Object> args = Map.of("orderId", "ORD-100234", "amount", "2990");
        SubmitResult first = submit(args);
        SubmitResult second = submit(args);
        assertFalse(first.reused());
        assertTrue(second.reused());
        assertSame(first.ticket(), second.ticket());
        assertEquals(1, service.dedupeHits());
    }

    @Test
    @DisplayName("参数不同就是不同的单")
    void differentArgsCreateDifferentTickets() {
        SubmitResult a = submit(Map.of("orderId", "ORD-1", "amount", "2990"));
        SubmitResult b = submit(Map.of("orderId", "ORD-1", "amount", "299"));
        assertNotEquals(a.ticket().id(), b.ticket().id());
    }

    @Test
    @DisplayName("发起人不能审批自己的请求")
    void selfApprovalIsRejected() {
        SubmitResult result = submit(Map.of("orderId", "ORD-1", "amount", "2990"));
        ApprovalException ex = assertThrows(ApprovalException.class,
                () -> service.decide(result.ticket().id(), "agent", true, "自己批自己"));
        assertEquals("SELF_APPROVAL", ex.code());
        assertEquals(ApprovalStatus.PENDING, result.ticket().status());
    }

    @Test
    @DisplayName("同一张单只能被决定一次")
    void decisionIsOnce() {
        SubmitResult result = submit(Map.of("orderId", "ORD-1", "amount", "2990"));
        service.decide(result.ticket().id(), "alice", true, "已核对订单");
        ApprovalException ex = assertThrows(ApprovalException.class,
                () -> service.decide(result.ticket().id(), "bob", false, "我又反悔了"));
        assertEquals("NOT_PENDING", ex.code());
        assertEquals(ApprovalStatus.APPROVED, result.ticket().status());
    }

    @Test
    @DisplayName("等到超时按拒绝处理,不是默认放行")
    void timeoutBecomesExpired() {
        ApprovalService shortLived = new ApprovalService(Duration.ofMillis(300));
        SubmitResult result = shortLived.submit("run-9", "s1", "deleteCustomer", RiskLevel.DESTRUCTIVE,
                Map.of("customerId", "C-77"), "删除客户", "不可逆", "agent");
        ApprovalStatus status = shortLived.await(result.ticket().id(), 150);
        assertEquals(ApprovalStatus.EXPIRED, status);
    }

    @Test
    @DisplayName("审批通过后参数被改,hash 对不上,必须拒绝执行")
    void argsChangedAfterApprovalAreBlocked() {
        Map<String, Object> approved = Map.of("orderId", "ORD-1", "amount", "299");
        SubmitResult result = submit(approved);
        service.decide(result.ticket().id(), "alice", true, "ok");

        boolean executed = service.consume(result.ticket().id(),
                Map.of("orderId", "ORD-1", "amount", "29900"));

        assertFalse(executed);
        assertFalse(result.ticket().argsMatched());
        assertEquals(ApprovalStatus.APPROVED, result.ticket().status());
    }

    @Test
    @DisplayName("参数一致才放行,并且只能消费一次")
    void consumeOnce() {
        Map<String, Object> args = Map.of("orderId", "ORD-1", "amount", "299");
        SubmitResult result = submit(args);
        service.decide(result.ticket().id(), "alice", true, "ok");

        assertTrue(service.consume(result.ticket().id(), args));
        assertEquals(ApprovalStatus.CONSUMED, result.ticket().status());
        assertFalse(service.consume(result.ticket().id(), args));
    }

    @Test
    @DisplayName("过期清理会把昨天的单子清掉")
    void sweepExpiresOldTickets() {
        ApprovalService shortLived = new ApprovalService(Duration.ofMillis(50));
        SubmitResult result = shortLived.submit("run-9", "s1", "deleteCustomer", RiskLevel.DESTRUCTIVE,
                Map.of("customerId", "C-77"), "删除客户", "不可逆", "agent");
        try {
            Thread.sleep(80);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        assertEquals(1, shortLived.sweep());
        assertEquals(ApprovalStatus.EXPIRED, result.ticket().status());
    }

    @Test
    @DisplayName("审批卡片给的是后果,不是 JSON")
    void digestExplainsConsequence() {
        ArgumentDigest digest = ArgumentDigest.describe("refundOrder",
                Map.of("orderId", "ORD-100234", "amount", "2990", "orderPaid", "299", "reason", "客户要求"));
        String text = digest.toText();
        assertTrue(text.contains("退款金额"));
        assertTrue(text.contains("退款额超过实付"));
        assertTrue(digest.lines().stream().anyMatch(ArgumentDigest.Line::highlight));
    }
}
