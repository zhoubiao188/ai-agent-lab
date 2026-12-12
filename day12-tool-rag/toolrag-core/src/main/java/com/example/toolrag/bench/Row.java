package com.example.toolrag.bench;

/**
 * 一行的评测结果。
 *
 * <p>字段顺序是刻意的:先正确性(成功/误伤/缺失),再体积,再钱,最后延迟。
 * 如果一张表的第一列是"省了多少 token",这张表基本没法用来做决策。
 */
public record Row(
        String config,
        int turns,
        int success,
        double successRate,
        int harmful,
        int absent,
        int retried,
        int recovered,
        double avgTools,
        int avgToolTokens,
        int avgInputTokens,
        double cacheHitPct,
        double costPer1k,
        double churnPer1k,
        long avgMs,
        long p95Ms) {
}
