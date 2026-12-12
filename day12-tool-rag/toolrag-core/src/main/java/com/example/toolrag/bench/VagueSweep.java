package com.example.toolrag.bench;

import com.example.toolrag.plan.PlanConfig;

/**
 * 模糊追问占比扫描:核心集的"回本点"在哪。
 *
 * <p>核心集不是免费的:12 个工具 ≈ 1450 token,每一轮都在付。
 * 它买到的是"检索彻底失灵时手里还有工具"。这笔买卖值不值,
 * 完全取决于线上有多少轮是"嗯,接着来"。
 */
public final class VagueSweep {

    private static final double[] RATES = {0.05, 0.18, 0.35, 0.55};

    private VagueSweep() {
    }

    public static java.util.List<VagueRow> run() {
        PlanConfig rag = PlanConfig.matrix().get(2);   // T2 top8 + id 序
        PlanConfig core = PlanConfig.matrix().get(6);  // T6 核心 + 粘性
        java.util.List<VagueRow> rows = new java.util.ArrayList<>();
        for (double rate : RATES) {
            Row a = ToolBench.runOne(rag, rate);
            Row b = ToolBench.runOne(core, rate);
            rows.add(new VagueRow(rate, a.successRate(), a.harmful(), a.absent(), a.costPer1k(),
                    b.successRate(), b.harmful(), b.absent(), b.costPer1k()));
        }
        return rows;
    }

    public static String format(java.util.List<VagueRow> rows) {
        StringBuilder sb = new StringBuilder();
        sb.append(String.format("%10s | %8s %6s %6s %9s | %8s %6s %6s %9s%n",
                "模糊占比", "T2成功", "误伤", "缺失", "T2元/千", "T6成功", "误伤", "缺失", "T6元/千"));
        for (VagueRow r : rows) {
            sb.append(String.format("%9.0f%% | %7.1f%% %6d %6d %9.1f | %7.1f%% %6d %6d %9.1f%n",
                    r.vagueRate() * 100, r.ragSuccess() * 100, r.ragHarmful(), r.ragAbsent(), r.ragCost(),
                    r.coreSuccess() * 100, r.coreHarmful(), r.coreAbsent(), r.coreCost()));
        }
        return sb.toString();
    }
}
