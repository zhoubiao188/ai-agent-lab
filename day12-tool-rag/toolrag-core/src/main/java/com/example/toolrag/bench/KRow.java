package com.example.toolrag.bench;

/**
 * top-K 扫描的一行:K 越大,召回越高,上下文越贵,选错也越多。
 * 这四个数放在一起才有意义,单看召回会让人一路把 K 调到 32。
 */
public record KRow(
        int k,
        double recall,
        int avgToolTokens,
        double successRate,
        int harmful,
        double costPer1k,
        double cacheHitPct) {
}
