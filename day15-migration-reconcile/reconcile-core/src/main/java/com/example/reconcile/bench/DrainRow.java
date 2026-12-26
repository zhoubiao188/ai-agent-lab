package com.example.reconcile.bench;

/** 表 3 的一行:排水先行的等待上限,换来多少交班单下降、付出多少延迟。 */
public record DrainRow(String window, int total, int fallback, double fallbackPct,
                       double p50Sec, double p95Sec, double maxSec) {
}
