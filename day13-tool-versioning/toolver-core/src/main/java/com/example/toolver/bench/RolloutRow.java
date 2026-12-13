package com.example.toolver.bench;

/**
 * 一行的发布策略结果。
 *
 * <p>列的顺序是刻意的:先正确性(pin 错误),再命中率,再钱,再延迟。
 * 一张表如果第一列是"省了多少钱",它就没法用来做决策 —— 省下来的钱
 * 可能是拿"老会话调不到工具"换的。
 */
public record RolloutRow(
        String name,
        String layout,
        boolean pin,
        int batchDays,
        int releases,
        int turns,
        double hitPct,
        double deployHitPct,
        double costPer1k,
        double rebuildYuanPerRelease,
        int pinErr,
        double pinErrPer1k,
        int maxVersions,
        int toolTokensPerTurn,
        long avgMs,
        long p95Ms) {
}
