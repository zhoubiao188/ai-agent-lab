package com.example.guard.approval;

import com.example.guard.policy.RiskLevel;
import com.example.guard.util.Hashes;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.LongAdder;

/**
 * 审批服务:发起、去重、等人、绑定参数、超时清理。
 *
 * <p>内存实现,但接口是按"会换成 Redis + 消息队列"的样子设计的:
 * 所有状态都在 ticket 上,服务本身无状态(除索引)。
 * 换成 Redis 时,await 会变成"订阅审批事件",其余逻辑不用改。
 */
public final class ApprovalService {

    private final Map<String, ApprovalTicket> tickets = new ConcurrentHashMap<>();
    private final Map<String, String> dedupeIndex = new ConcurrentHashMap<>();
    private final AtomicInteger counter = new AtomicInteger();
    private final LongAdder dedupeHits = new LongAdder();
    private final Duration ttl;
    private final Clock clock;

    public ApprovalService(Duration ttl) {
        this(ttl, Clock.systemUTC());
    }

    public ApprovalService(Duration ttl, Clock clock) {
        if (ttl == null || ttl.isZero() || ttl.isNegative()) {
            throw new IllegalArgumentException("审批有效期必须为正");
        }
        this.ttl = ttl;
        this.clock = clock;
    }

    public Duration ttl() {
        return ttl;
    }

    public long dedupeHits() {
        return dedupeHits.sum();
    }

    /**
     * 发起审批。相同 (run, step, tool, args) 复用同一张单,避免 Agent 因为重试
     * 把同一个请求刷成十条待办,把审批人训练成无脑点通过。
     */
    public SubmitResult submit(String runId,
                               String stepId,
                               String tool,
                               RiskLevel risk,
                               Map<String, Object> args,
                               String summary,
                               String reason,
                               String requestedBy) {
        String argsHash = Hashes.digestOf(args);
        String dedupeKey = runId + "|" + stepId + "|" + tool + "|" + argsHash;

        synchronized (this) {
            String existingId = dedupeIndex.get(dedupeKey);
            if (existingId != null) {
                ApprovalTicket existing = tickets.get(existingId);
                if (existing != null && !isExpired(existing)) {
                    dedupeHits.increment();
                    return new SubmitResult(existing, true);
                }
            }
            String id = String.format("AP-%04d", counter.incrementAndGet());
            ApprovalTicket ticket = new ApprovalTicket(
                    id, dedupeKey, runId, stepId, tool, risk, args, argsHash,
                    requestedBy, summary, reason, clock.instant(), ttl);
            tickets.put(id, ticket);
            dedupeIndex.put(dedupeKey, id);
            return new SubmitResult(ticket, false);
        }
    }

    public ApprovalTicket require(String id) {
        ApprovalTicket ticket = tickets.get(id);
        if (ticket == null) {
            throw new ApprovalException("APPROVAL_NOT_FOUND", "审批单不存在: " + id);
        }
        return ticket;
    }

    public ApprovalTicket decide(String id, String approver, boolean approve, String note) {
        ApprovalTicket ticket = require(id);
        if (approver == null || approver.isBlank()) {
            throw new ApprovalException("APPROVER_REQUIRED", "必须给出审批人");
        }
        if (approver.equals(ticket.requestedBy())) {
            throw new ApprovalException("SELF_APPROVAL",
                    "发起人 " + approver + " 不能审批自己发起的请求,请换一个有权限的人");
        }
        if (!ticket.decide(approver, approve, note)) {
            throw new ApprovalException("NOT_PENDING",
                    "审批单 " + id + " 当前状态是 " + ticket.status() + ",不能重复决定");
        }
        return ticket;
    }

    /** 挂起等待。超时返回 EXPIRED,调用方必须按"拒绝"处理。 */
    public ApprovalStatus await(String id, long waitMillis) {
        try {
            return require(id).await(waitMillis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return ApprovalStatus.EXPIRED;
        }
    }

    /**
     * 执行前绑定参数。hash 不一致说明审批之后参数被改过,必须拒绝。
     *
     * @return true 表示可以执行(状态已置为 CONSUMED)
     */
    public boolean consume(String id, Map<String, Object> actualArgs) {
        ApprovalTicket ticket = require(id);
        return ticket.bindArgs(Hashes.digestOf(actualArgs));
    }

    public List<ApprovalTicket> pending() {
        return tickets.values().stream()
                .filter(ApprovalTicket::pending)
                .sorted(Comparator.comparing(ApprovalTicket::createdAt))
                .toList();
    }

    public List<ApprovalTicket> recent(int limit) {
        return tickets.values().stream()
                .sorted(Comparator.comparing(ApprovalTicket::createdAt).reversed())
                .limit(limit)
                .toList();
    }

    public Map<ApprovalStatus, Long> counts() {
        Map<ApprovalStatus, Long> result = new EnumMap<>(ApprovalStatus.class);
        for (ApprovalStatus status : ApprovalStatus.values()) {
            result.put(status, 0L);
        }
        for (ApprovalTicket ticket : tickets.values()) {
            result.merge(ticket.status(), 1L, Long::sum);
        }
        return result;
    }

    /** 定时清理:把过了有效期的 PENDING 标成 EXPIRED,别让人第二天还在批昨天的单。 */
    public int sweep() {
        Instant now = clock.instant();
        int expired = 0;
        for (ApprovalTicket ticket : tickets.values()) {
            if (ticket.expireIfDue(now)) {
                expired++;
            }
        }
        return expired;
    }

    private boolean isExpired(ApprovalTicket ticket) {
        return ticket.expiresAt().isBefore(clock.instant());
    }
}
