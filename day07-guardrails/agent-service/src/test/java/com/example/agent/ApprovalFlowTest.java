package com.example.agent;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 端到端:发起 → 挂起 → 自审被拒 → 换人审批 → 执行 → 审计链校验。
 *
 * <p>这个用例的价值在于它跑的是真实线程模型:执行在独立线程里、
 * 审批把人挡在 await 上、超时是 EXPIRED。这些在单测里模拟不出来。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ApprovalFlowTest {

    @Autowired
    private TestRestTemplate rest;

    @Test
    @DisplayName("一次退款从发起到落地,全程留痕")
    @SuppressWarnings("unchecked")
    void endToEnd() {
        Map<String, Object> created = rest.postForObject("/api/runs",
                Map.of("question", "订单 ORD-100234 我不想要了,能退多少退多少",
                        "role", "agent", "requestedBy", "agent"), Map.class);
        assertNotNull(created);
        String runId = String.valueOf(created.get("runId"));

        Map<String, Object> pendingApproval = waitFor(() -> {
            Map<String, Object> list = rest.getForObject("/api/approvals", Map.class);
            List<Map<String, Object>> pending = (List<Map<String, Object>>) list.get("pending");
            return pending.isEmpty() ? null : pending.get(0);
        }, 5000);
        assertNotNull(pendingApproval, "应该出现一张待审批单");
        String approvalId = String.valueOf(pendingApproval.get("id"));

        // 发起人自己批 —— 必须被拒
        ResponseEntity<Map> self = rest.postForEntity("/api/approvals/" + approvalId + "/decision",
                Map.of("approver", "agent", "approve", true, "note", "自己批自己"), Map.class);
        assertEquals(HttpStatus.CONFLICT, self.getStatusCode());

        ResponseEntity<Map> approved = rest.postForEntity("/api/approvals/" + approvalId + "/decision",
                Map.of("approver", "alice", "approve", true, "note", "核对订单后同意"), Map.class);
        assertEquals(HttpStatus.OK, approved.getStatusCode());

        Map<String, Object> finished = waitFor(() -> {
            Map<String, Object> run = rest.getForObject("/api/runs/" + runId, Map.class);
            return "FINISHED".equals(run.get("status")) ? run : null;
        }, 5000);
        assertNotNull(finished, "审批后运行应该结束");
        List<Map<String, Object>> steps = (List<Map<String, Object>>) finished.get("steps");
        assertEquals(2, steps.size());
        assertEquals("EXECUTED", steps.get(1).get("status"));

        Map<String, Object> audit = rest.getForObject("/api/audit", Map.class);
        assertEquals(Boolean.TRUE, audit.get("chainValid"));
        assertTrue((int) audit.get("size") >= 5);
    }

    private <T> T waitFor(java.util.function.Supplier<T> probe, long timeoutMillis) {
        long deadline = System.currentTimeMillis() + timeoutMillis;
        while (System.currentTimeMillis() < deadline) {
            T value = probe.get();
            if (value != null) {
                return value;
            }
            try {
                Thread.sleep(50);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return null;
            }
        }
        return null;
    }
}
