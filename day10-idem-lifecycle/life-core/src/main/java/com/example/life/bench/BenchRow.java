package com.example.life.bench;

/**
 * 一行评测结果。指标分成四组,正好对应四个要回答的问题:
 *
 * <p>钱:duplicateOrders / duplicateMoney —— 一个意图扣了几次钱。
 * <p>语义:drift —— 重试拿到的响应和第一次是否一样。没重复扣款 ≠ 幂等。
 * <p>副作用:doubleNotify —— 约束管不到的短信发了几条。
 * <p>成本:hotPeak / archiveRows / p95 —— 这套策略要付多少存储和延迟。
 */
public record BenchRow(
        String config,
        String scenario,
        int orders,
        int attempts,
        int executions,
        int duplicateOrders,
        int duplicateMoney,
        int doubleNotify,
        int drift,
        int blocked,
        int replayed,
        int stuck,
        long hotPeak,
        long archiveRows,
        double avgMs,
        double p95Ms
) {
}
