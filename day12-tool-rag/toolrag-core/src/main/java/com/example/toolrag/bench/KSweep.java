package com.example.toolrag.bench;

import com.example.toolrag.catalog.ToolCatalog;
import com.example.toolrag.catalog.ToolSpec;
import com.example.toolrag.llm.Session;
import com.example.toolrag.llm.SessionCorpus;
import com.example.toolrag.llm.Turn;
import com.example.toolrag.plan.PlanConfig;
import com.example.toolrag.retrieve.Bm25;
import com.example.toolrag.retrieve.Scored;
import com.example.toolrag.util.Stats;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * K 值扫描:召回率单独算,不看行为模型。
 *
 * <p>召回的定义是"这一轮必须用的工具,有没有进候选"。它和"任务成功"是两件事:
 * 候选里有一堆同族工具时,召回 100% 也会选错动词。
 */
public final class KSweep {

    private static final int[] KS = {4, 6, 8, 12, 16, 24, 32};

    private KSweep() {
    }

    public static List<KRow> run() {
        ToolCatalog catalog = ToolCatalog.standard();
        Bm25 index = Bm25.of(catalog);
        List<Session> sessions = SessionCorpus.generate(SessionCorpus.SESSIONS, ToolBench.SEED);

        List<KRow> rows = new ArrayList<>();
        for (int k : KS) {
            int hit = 0;
            int total = 0;
            for (Session s : sessions) {
                for (Turn t : s.turns()) {
                    List<Scored> ranked = index.rank(t.query(), k + 1);
                    Set<String> pool = new HashSet<>();
                    for (Scored sc : ranked) {
                        if (sc.score() > 0) {
                            pool.add(sc.tool().id());
                        }
                    }
                    for (String id : t.required()) {
                        total++;
                        if (pool.contains(id)) {
                            hit++;
                        }
                    }
                }
            }
            PlanConfig cfg = new PlanConfig("K=" + k, PlanConfig.Mode.RAG_STABLE, k);
            Row r = ToolBench.runOne(cfg);
            rows.add(new KRow(k, Stats.round(hit / (double) total), r.avgToolTokens(),
                    r.successRate(), r.harmful(), r.costPer1k(), r.cacheHitPct()));
        }
        return rows;
    }

    public static String format(List<KRow> rows) {
        StringBuilder sb = new StringBuilder();
        sb.append(String.format("%4s %8s %10s %8s %6s %9s %7s%n",
                "K", "召回", "工具tok", "成功率", "误伤", "元/千轮", "命中%"));
        for (KRow r : rows) {
            sb.append(String.format("%4d %7.1f%% %10d %7.1f%% %6d %9.1f %6.1f%%%n",
                    r.k(), r.recall() * 100, r.avgToolTokens(), r.successRate() * 100,
                    r.harmful(), r.costPer1k(), r.cacheHitPct()));
        }
        return sb.toString();
    }

    /** 目录里到底有几个工具:文章开头要用这个数,别手写。 */
    public static String catalogSummary() {
        ToolCatalog c = ToolCatalog.standard();
        ToolSpec first = c.tools().get(0);
        return "工具 %d 个 / 全量 %d token / 平均 %.0f token 一个 / 示例 %s(%s)".formatted(
                c.size(), c.totalTokens(), c.totalTokens() / (double) c.size(), first.name(), first.id());
    }
}
