package com.example.guard.approval;

import com.example.guard.policy.RiskLevel;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;

/**
 * 一张审批单。
 *
 * <p>它必须冻结的东西比想象中多:不只是"谁要干什么",还有
 * <b>执行时的参数快照和它的 hash</b>。少了这个 hash,审批就有 TOCTOU 空子:
 * 人看到的是"退款 299",点通过,Agent 在真正执行前把参数改成 29900。
 */
public final class ApprovalTicket {

    private final String id;
    private final String dedupeKey;
    private final String runId;
    private final String stepId;
    private final String tool;
    private final RiskLevel risk;
    private final Map<String, Object> args;
    private final String argsHash;
    private final String requestedBy;
    private final String summary;
    private final String reason;
    private final Instant createdAt;
    private final Instant expiresAt;

    private volatile ApprovalStatus status = ApprovalStatus.PENDING;
    private volatile String decidedBy;
    private volatile String note;
    private volatile Instant decidedAt;
    private volatile boolean argsMatched = true;

    public ApprovalTicket(String id,
                          String dedupeKey,
                          String runId,
                          String stepId,
                          String tool,
                          RiskLevel risk,
                          Map<String, Object> args,
                          String argsHash,
                          String requestedBy,
                          String summary,
                          String reason,
                          Instant createdAt,
                          Duration ttl) {
        this.id = id;
        this.dedupeKey = dedupeKey;
        this.runId = runId;
        this.stepId = stepId;
        this.tool = tool;
        this.risk = risk;
        this.args = Map.copyOf(args);
        this.argsHash = argsHash;
        this.requestedBy = requestedBy;
        this.summary = summary;
        this.reason = reason;
        this.createdAt = createdAt;
        this.expiresAt = createdAt.plus(ttl);
    }

    public String id() {
        return id;
    }

    public String dedupeKey() {
        return dedupeKey;
    }

    public String runId() {
        return runId;
    }

    public String stepId() {
        return stepId;
    }

    public String tool() {
        return tool;
    }

    public RiskLevel risk() {
        return risk;
    }

    public Map<String, Object> args() {
        return args;
    }

    public String argsHash() {
        return argsHash;
    }

    public String requestedBy() {
        return requestedBy;
    }

    public String summary() {
        return summary;
    }

    public String reason() {
        return reason;
    }

    public Instant createdAt() {
        return createdAt;
    }

    public Instant expiresAt() {
        return expiresAt;
    }

    public ApprovalStatus status() {
        return status;
    }

    public String decidedBy() {
        return decidedBy;
    }

    public String note() {
        return note;
    }

    public Instant decidedAt() {
        return decidedAt;
    }

    public boolean argsMatched() {
        return argsMatched;
    }

    public boolean pending() {
        return status == ApprovalStatus.PENDING;
    }

    /**
     * 审批决定。同一个单子只有第一次调用生效,后到的返回 false。
     *
     * <p>这个"只有第一次生效"必须由 ticket 自己保证,不能靠上层判断 ——
     * 两个审批人同时点的时候,上层读到的都是 PENDING。
     */
    public synchronized boolean decide(String approver, boolean approve, String note) {
        if (status != ApprovalStatus.PENDING) {
            return false;
        }
        this.status = approve ? ApprovalStatus.APPROVED : ApprovalStatus.REJECTED;
        this.decidedBy = approver;
        this.note = note;
        this.decidedAt = Instant.now();
        notifyAll();
        return true;
    }

    /**
     * 等结果。超时视为拒绝(EXPIRED),不是"默认放行"。
     *
     * <p>用 wait(剩余毫秒) 而不是轮询,是因为一次审批可能挂 30 秒,
     * 轮询会把线程和 CPU 都耗在没意义的循环上。
     */
    public synchronized ApprovalStatus await(long waitMillis) throws InterruptedException {
        long deadline = System.nanoTime() + Math.max(0, waitMillis) * 1_000_000L;
        while (status == ApprovalStatus.PENDING) {
            long remaining = (deadline - System.nanoTime()) / 1_000_000L;
            if (remaining <= 0) {
                status = ApprovalStatus.EXPIRED;
                decidedAt = Instant.now();
                note = "审批超时,按拒绝处理";
                break;
            }
            wait(remaining);
        }
        return status;
    }

    /** 到期未处理 → EXPIRED。返回 true 表示这次真的过期了。 */
    public synchronized boolean expireIfDue(Instant now) {
        if (status != ApprovalStatus.PENDING || !expiresAt.isBefore(now)) {
            return false;
        }
        status = ApprovalStatus.EXPIRED;
        decidedAt = now;
        note = "审批超时,按拒绝处理";
        notifyAll();
        return true;
    }

    /** 执行前校验参数是否与审批时一致。 */
    public synchronized boolean bindArgs(String actualHash) {
        if (status != ApprovalStatus.APPROVED) {
            return false;
        }
        if (!this.argsHash.equals(actualHash)) {
            this.argsMatched = false;
            this.note = "参数在审批后发生变化,拒绝执行";
            return false;
        }
        this.status = ApprovalStatus.CONSUMED;
        this.decidedAt = decidedAt == null ? Instant.now() : decidedAt;
        return true;
    }
}
