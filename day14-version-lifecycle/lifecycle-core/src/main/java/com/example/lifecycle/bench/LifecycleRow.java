package com.example.lifecycle.bench;

/**
 * 一行实验结果。
 *
 * <p>列的顺序是有意安排的:先是正确性代价(迁移、截断、误回收),再是钱,
 * 最后是版本台账。把"省了多少钱"放第一列的表没法用来做决策 —— 省下来的钱
 * 可能是拿"长任务被硬切"换的。
 */
public record LifecycleRow(
        String name,
        String migration,
        int turns,
        double hitPct,
        double costPer1k,
        double extraPer1k,
        double tokenYuanPerDay,
        double holdYuanPerDay,
        double totalYuanPerDay,
        int peakVersions,
        double avgVersions,
        double versionDays,
        double zombieDays,
        int migrations,
        double migrationsPer1k,
        int wastedMigrations,
        int coldStarts,
        int misReclaims,
        int warmupCalls,
        double contextKeptPct) {
}
