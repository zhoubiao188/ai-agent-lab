package com.example.life.bench;

import java.util.List;

/**
 * 重试剧本。真正决定"键该活多久"的不是你的架构,是**客户端会怎么重试**。
 *
 * <p>这三条曲线都来自真实系统:
 * <p>P1 秒级重试:前端 fetch 失败立刻退避重试,最长几分钟。
 * <p>P2 离线队列:手机断网时把请求塞进本地队列,联网后重放,可以跨天。
 * <p>P3 跨天批处理:对账任务、人工补单、上游补偿作业,动辄几天。
 *
 * <p>24 小时 TTL 在 P1 完全够用,在 P2 刚好卡在边界上,在 P3 是必然漏。
 * 这就是为什么"TTL 设 24 小时"从来不是一个技术决定,而是一个**对失败模式的假设**。
 */
public record Scenario(String name, String note, List<Long> retryOffsetsMillis) {

    private static final long MINUTE = 60_000L;
    private static final long HOUR = 3_600_000L;
    private static final long DAY = 86_400_000L;

    public static Scenario fastRetry() {
        return new Scenario("P1 · 秒级重试",
                "前端退避重试,4 次,最长 5 分钟",
                List.of(0L, 2_000L, 30_000L, 5 * MINUTE));
    }

    public static Scenario offlineQueue() {
        return new Scenario("P2 · 离线队列",
                "手机断网入队,联网重放,最长 50 小时",
                List.of(0L, 2 * MINUTE, 4 * HOUR, 26 * HOUR, 50 * HOUR));
    }

    public static Scenario batchReconcile() {
        return new Scenario("P3 · 跨天批处理",
                "对账作业 + 人工补单,最长 7 天",
                List.of(0L, 5 * MINUTE, 25 * HOUR, 4 * DAY, 7 * DAY));
    }

    public int attempts() {
        return retryOffsetsMillis.size();
    }

    public long spanMillis() {
        return retryOffsetsMillis.get(retryOffsetsMillis.size() - 1);
    }
}
