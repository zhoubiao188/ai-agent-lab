package com.example.toolrag.bench;

/** 模糊追问占比扫描的一行:同一批 240 轮,T2(纯检索)与 T6(核心+粘性)对照。 */
public record VagueRow(
        double vagueRate,
        double ragSuccess,
        int ragHarmful,
        int ragAbsent,
        double ragCost,
        double coreSuccess,
        int coreHarmful,
        int coreAbsent,
        double coreCost) {
}
