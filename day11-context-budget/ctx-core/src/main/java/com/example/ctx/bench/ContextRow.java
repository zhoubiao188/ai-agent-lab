package com.example.ctx.bench;

/**
 * 一行装配实验的结果。
 *
 * <p>{@code costPer1k} 是"一千次同样的调用要花多少钱(元)",用这个单位是因为单次成本太小,
 * 小数点后一片零,没人看得出差别。
 */
public record ContextRow(String config,
                         int tasks,
                         int success,
                         double successRate,
                         int missingEvidence,
                         int memoryLost,
                         int degraded,
                         int lowCapability,
                         int distracted,
                         int avgInputTokens,
                         int avgRawTokens,
                         double tokenSavePct,
                         double cacheHitPct,
                         double costPer1k,
                         double savedPer1k,
                         double avgMs,
                         double p95Ms) {
}
