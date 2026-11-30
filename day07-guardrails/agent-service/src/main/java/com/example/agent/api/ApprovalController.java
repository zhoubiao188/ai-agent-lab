package com.example.agent.api;

import com.example.guard.approval.ApprovalService;
import com.example.guard.approval.ApprovalStatus;
import com.example.guard.approval.ApprovalTicket;
import com.example.guard.approval.ArgumentDigest;
import com.example.guard.audit.AuditLog;
import com.example.guard.taint.InjectionDetector;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/approvals")
public class ApprovalController {

    private final ApprovalService approvals;
    private final AuditLog audit;

    public ApprovalController(ApprovalService approvals, AuditLog audit) {
        this.approvals = approvals;
        this.audit = audit;
    }

    @GetMapping
    public Map<String, Object> list() {
        List<Map<String, Object>> pending = approvals.pending().stream().map(this::view).toList();
        List<Map<String, Object>> recent = approvals.recent(20).stream().map(this::view).toList();
        return Map.of(
                "pending", pending,
                "recent", recent,
                "counts", approvals.counts(),
                "dedupeHits", approvals.dedupeHits());
    }

    @PostMapping("/{id}/decision")
    public Map<String, Object> decide(@PathVariable String id, @RequestBody DecisionRequest request) {
        ApprovalTicket ticket = approvals.decide(id, request.approver(), request.approve(), request.note());
        return view(ticket);
    }

    private Map<String, Object> view(ApprovalTicket ticket) {
        ArgumentDigest digest = ArgumentDigest.describe(ticket.tool(), ticket.args());
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("id", ticket.id());
        view.put("runId", ticket.runId());
        view.put("stepId", ticket.stepId());
        view.put("tool", ticket.tool());
        view.put("risk", ticket.risk().label());
        view.put("headline", digest.headline());
        view.put("lines", digest.lines());
        view.put("summary", digest.toText());
        view.put("reason", ticket.reason());
        view.put("requestedBy", ticket.requestedBy());
        view.put("argsHash", ticket.argsHash().substring(0, 12));
        view.put("status", ticket.status().name());
        view.put("decidedBy", ticket.decidedBy());
        view.put("note", ticket.note());
        view.put("expiresAt", ticket.expiresAt().toEpochMilli());
        return view;
    }

    public record DecisionRequest(String approver, boolean approve, String note) {
    }
}
