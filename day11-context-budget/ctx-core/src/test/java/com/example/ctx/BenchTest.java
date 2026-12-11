package com.example.ctx;

import com.example.ctx.bench.ContextBench;
import com.example.ctx.bench.ContextRow;
import com.example.ctx.bench.CostCurve;
import com.example.ctx.bench.CurveRow;
import com.example.ctx.bench.RouterBench;
import com.example.ctx.bench.RouterRow;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 这三条测试不是"功能测试",是<b>结论测试</b>:它们锁住的是文章里那几个数字的方向。
 * 方向反了说明模型改了,文章跟着作废,这比数字漂移更严重。
 */
class BenchTest {

    private static ContextRow row(List<ContextRow> rows, String prefix) {
        return rows.stream().filter(r -> r.config().startsWith(prefix)).findFirst().orElseThrow();
    }

    @Test
    @DisplayName("七种配置的数字都在合理区间内")
    void contextBenchSane() {
        List<ContextRow> rows = ContextBench.runAll();
        assertEquals(7, rows.size());
        ContextBench.assertSane(rows);
        for (ContextRow r : rows) {
            assertTrue(r.successRate() > 0.3, r.config() + " 成功率过低 " + r.successRate());
            assertTrue(r.avgInputTokens() > 0, r.config());
            assertTrue(r.costPer1k() > 0, r.config());
        }
    }

    @Test
    @DisplayName("稳定前缀 + 缓存:命中率应显著高于 0,且成本低于纯淘汰")
    void cacheHelps() {
        List<ContextRow> rows = ContextBench.runAll();
        ContextRow c2 = row(rows, "C2");
        ContextRow c4 = row(rows, "C4");
        ContextRow c5 = row(rows, "C5");
        assertTrue(c4.cacheHitPct() > 0.9, "缓存命中率 " + c4.cacheHitPct());
        assertTrue(c4.costPer1k() < c2.costPer1k(), "缓存应该更便宜");
        assertTrue(c5.cacheHitPct() < 0.05, "前缀里塞追踪号之后命中率应归零,实际 " + c5.cacheHitPct());
    }

    @Test
    @DisplayName("尾部截断的失败原因必须集中在证据丢失/系统提示词丢失")
    void tailFailsOnEvidence() {
        List<ContextRow> rows = ContextBench.runAll();
        ContextRow c1 = row(rows, "C1");
        assertTrue(c1.missingEvidence() + c1.memoryLost() > 50,
                "尾部截断应该大量丢证据/记忆,实际 " + (c1.missingEvidence() + c1.memoryLost()));
        assertTrue(c1.successRate() < row(rows, "C4").successRate());
    }

    @Test
    @DisplayName("路由:成本降幅应大于成功率降幅,升级重试能把成功率拉回来一半以上")
    void routerTradeoff() {
        List<RouterRow> rows = RouterBench.runAll();
        assertEquals(6, rows.size());
        RouterBench.assertEscalationHelps(rows);
        RouterRow large = rows.get(2);
        RouterRow esc = rows.get(4);
        assertTrue(esc.avgCostPer1k() < large.avgCostPer1k(), "路由必须更便宜");
        assertTrue(esc.successRate() >= large.successRate() - 0.08,
                "升级重试后成功率不该掉超过 8 个点,实际 " + esc.successRate());
        assertTrue(esc.escalated() > 0, "总该有判错的");
        RouterRow tight = rows.get(5);
        assertTrue(tight.successRate() > 0.97, "预算按档位收紧后成功率应接近全大模型,实际 " + tight.successRate());
        assertTrue(tight.avgCostPer1k() < large.avgCostPer1k() * 0.3, "成本仍应远低于全大模型");
    }

    @Test
    @DisplayName("成本曲线:12 轮之后,预算 + 缓存的总成本应显著低于全量重发")
    void curveShowsQuadratic() {
        List<CurveRow> rows = CostCurve.run();
        assertEquals(CostCurve.TURNS, rows.size());
        CurveRow last = rows.get(rows.size() - 1);
        CurveRow first = rows.get(0);
        assertTrue(last.rawTokens() > first.rawTokens() * 2, "全量上下文应随轮次明显增长");
        assertTrue(last.budgetedTokens() <= CostCurve.BUDGET, "预算必须守住");
        assertTrue(last.cumulativeBudgeted() < last.cumulativeRaw() * 0.6,
                "累计成本应至少省 40%: raw=" + last.cumulativeRaw() + " budget=" + last.cumulativeBudgeted());
        assertTrue(last.cumulativeRaw() / first.rawCost() > 20, "全量重发的累计成本是二次级的");
        assertFalse(rows.stream().anyMatch(r -> r.budgetedTokens() > CostCurve.BUDGET));
    }
}
