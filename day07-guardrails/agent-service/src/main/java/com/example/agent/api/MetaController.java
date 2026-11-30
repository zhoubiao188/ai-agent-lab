package com.example.agent.api;

import com.example.guard.approval.ApprovalService;
import com.example.guard.audit.AuditLog;
import com.example.guard.policy.PolicyEngine;
import com.example.guard.policy.ToolPolicy;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class MetaController {

    private final PolicyEngine policyEngine;
    private final AuditLog audit;
    private final ApprovalService approvals;

    public MetaController(PolicyEngine policyEngine, AuditLog audit, ApprovalService approvals) {
        this.policyEngine = policyEngine;
        this.audit = audit;
        this.approvals = approvals;
    }

    @GetMapping("/policy")
    public List<Map<String, Object>> policy() {
        return policyEngine.policies().stream().map(this::row).toList();
    }

    @GetMapping("/audit")
    public Map<String, Object> audit() {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("size", audit.size());
        view.put("chainValid", audit.verify());
        view.put("head", audit.head() == null ? AuditLog.GENESIS : audit.head().hash());
        view.put("entries", audit.all());
        return view;
    }

    @GetMapping("/stats")
    public Map<String, Object> stats() {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("approvalCounts", approvals.counts());
        view.put("pending", approvals.pending().size());
        view.put("dedupeHits", approvals.dedupeHits());
        view.put("auditSize", audit.size());
        view.put("auditChainValid", audit.verify());
        return view;
    }

    private Map<String, Object> row(ToolPolicy policy) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("tool", policy.tool());
        row.put("risk", policy.risk().label());
        row.put("riskWeight", policy.risk().weight());
        row.put("mode", policy.mode().name());
        row.put("amountArg", policy.amountArg());
        row.put("autoLimit", policy.autoLimit() == null ? null : policy.autoLimit().toPlainString());
        row.put("roles", policy.roles());
        row.put("note", policy.note());
        return row;
    }
}
