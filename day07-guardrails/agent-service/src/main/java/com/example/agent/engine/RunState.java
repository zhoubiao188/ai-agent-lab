package com.example.agent.engine;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/** 一次运行的内存状态。只服务于 demo 和前端,不做持久化。 */
public class RunState {

    private final String runId;
    private final String question;
    private final String role;
    private final String requestedBy;
    private final long createdAt = System.currentTimeMillis();
    private final List<Map<String, Object>> steps = new CopyOnWriteArrayList<>();

    private volatile String status = "RUNNING";
    private volatile boolean tainted;
    private volatile String lastApprovalId;

    public RunState(String runId, String question, String role, String requestedBy) {
        this.runId = runId;
        this.question = question;
        this.role = role;
        this.requestedBy = requestedBy;
    }

    public String runId() {
        return runId;
    }

    public String question() {
        return question;
    }

    public String role() {
        return role;
    }

    public String requestedBy() {
        return requestedBy;
    }

    public long createdAt() {
        return createdAt;
    }

    public String status() {
        return status;
    }

    public void status(String status) {
        this.status = status;
    }

    public boolean tainted() {
        return tainted;
    }

    public void tainted(boolean tainted) {
        this.tainted = tainted;
    }

    public String lastApprovalId() {
        return lastApprovalId;
    }

    public void lastApprovalId(String id) {
        this.lastApprovalId = id;
    }

    public void addStep(Map<String, Object> step) {
        steps.add(step);
    }

    public List<Map<String, Object>> steps() {
        return List.copyOf(steps);
    }

    public Map<String, Object> toView() {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("runId", runId);
        view.put("question", question);
        view.put("role", role);
        view.put("requestedBy", requestedBy);
        view.put("status", status);
        view.put("tainted", tainted);
        view.put("lastApprovalId", lastApprovalId);
        view.put("createdAt", createdAt);
        view.put("steps", steps());
        return view;
    }
}
