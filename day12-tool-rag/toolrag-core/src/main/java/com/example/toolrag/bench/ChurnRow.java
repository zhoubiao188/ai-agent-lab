package com.example.toolrag.bench;

/** 变更率扫描一行。 */
public record ChurnRow(double churnRate, double cacheHitPct, int avgUncachedTokens, double costPer1k, long avgMs) {
}
