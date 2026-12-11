package com.example.ctx;

import com.example.ctx.bench.ContextBench;
import com.example.ctx.bench.ContextRow;
import com.example.ctx.bench.CostCurve;
import com.example.ctx.bench.CurveRow;
import com.example.ctx.bench.RouterBench;
import com.example.ctx.bench.RouterRow;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * 不是断言,是"报告生成器":跑一遍三张表,按 Markdown 打出来。
 * 文章里的数字必须能由这个类重新生成 —— 否则三个月后没人知道那些数是哪来的。
 *
 * <p>{@code mvn -pl ctx-core test -Dtest=BenchReport -DfailIfNoTests=false}
 */
class BenchReport {

    @Test
    void printAll() {
        System.out.println("\n### 表 1 · 装配策略 × 200 任务\n");
        System.out.println("| 配置 | 成功 | 成功率 | 证据丢 | 记忆丢 | 降级 | 能力不足 | 注意力溢出 | 平均输入 | 省 token | 缓存命中 | 元/千次 | 缓存省 | 平均 ms | p95 ms |");
        System.out.println("| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |");
        for (ContextRow r : ContextBench.runAll()) {
            System.out.printf("| %s | %d | %.1f%% | %d | %d | %d | %d | %d | %d | %.1f%% | %.1f%% | %.4f | %.4f | %.0f | %.0f |%n",
                    r.config(), r.success(), r.successRate() * 100, r.missingEvidence(), r.memoryLost(), r.degraded(),
                    r.lowCapability(), r.distracted(), r.avgInputTokens(), r.tokenSavePct() * 100,
                    r.cacheHitPct() * 100, r.costPer1k(), r.savedPer1k(), r.avgMs(), r.p95Ms());
        }

        System.out.println("\n### 表 2 · 路由策略 × 400 任务\n");
        System.out.println("| 策略 | 成功 | 成功率 | 判小 | 判大 | 升级次数 | 升级救回 | 能力/降级失败 | 注意力溢出 | 证据/记忆丢 | 元/千次 | 成本指数 | 平均 ms | p95 ms |");
        System.out.println("| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |");
        for (RouterRow r : RouterBench.runAll()) {
            System.out.printf("| %s | %d | %.1f%% | %d | %d | %d | %d | %d | %d | %d | %.4f | %.0f | %.0f | %.0f |%n",
                    r.strategy(), r.success(), r.successRate() * 100, r.misrouteUnder(), r.misrouteOver(),
                    r.escalated(), r.escalateSuccess(), r.capFail(), r.distractFail(), r.evidenceLost(),
                    r.avgCostPer1k(), r.costVsLarge(), r.avgMs(), r.p95Ms());
        }

        System.out.println("\n### 表 3 · 12 轮会话成本曲线\n");
        System.out.println("| 轮次 | 全量 token | 预算 token | 本轮全量 | 本轮预算 | 累计全量 | 累计预算 | 命中 | 淘汰条数 |");
        System.out.println("| --- | --- | --- | --- | --- | --- | --- | --- | --- |");
        for (CurveRow r : CostCurve.run()) {
            System.out.printf("| %d | %d | %d | %.4f | %.4f | %.4f | %.4f | %s | %d |%n",
                    r.turn(), r.rawTokens(), r.budgetedTokens(), r.rawCost(), r.budgetedCost(),
                    r.cumulativeRaw(), r.cumulativeBudgeted(), r.cacheHit() ? "是" : "否", r.droppedItems());
        }

        List<ContextRow> rows = ContextBench.runAll();
        long totalDroppedEvidence = rows.stream().mapToLong(ContextRow::missingEvidence).sum();
        System.out.println("\n证据丢失总数(7 配置合计):" + totalDroppedEvidence);
    }
}
