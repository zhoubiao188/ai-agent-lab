package com.example.close;

import com.example.close.domain.Rule;
import com.example.close.sim.CloseSim;
import com.example.close.sim.QuietSim;
import com.example.close.sim.SealSim;
import com.example.close.sim.TombstoneSim;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 表 2 封口、表 3 静默窗、表 4 墓碑。 */
class LifecycleSimTest {

    @Test
    void neverSealingLeavesAFifthOfVersionsUndrained() {
        List<SealSim.Row> rows = SealSim.rows();
        SealSim.Row p0 = rows.get(0);
        assertEquals("P0", p0.code());
        assertEquals(226, p0.notDrained());
        assertEquals(22.6, p0.notDrainedPct());
        assertEquals(28.028, p0.meanDays(), 0.001);
        assertEquals(34.278, p0.meanNewCalls(), 0.001);
        assertEquals(30.0, p0.p95Days());
    }

    @Test
    void sealingImmediatelyCostsOnlyTheBacklog() {
        SealSim.Row p3 = SealSim.rows().get(3);
        assertEquals("P3", p3.code());
        assertEquals(0.0, p3.meanNewCalls());
        assertEquals(2, p3.notDrained());
        assertEquals(0.59, p3.meanDays(), 0.001);
        assertEquals(2.691, p3.p95Days(), 0.001);
    }

    @Test
    void gracePeriodIsNotFree() {
        List<SealSim.Row> rows = SealSim.rows();
        SealSim.Row p1 = rows.get(1);   // 宽限 24h
        SealSim.Row p2 = rows.get(2);   // 宽限 1h
        assertEquals(19, p1.notDrained());
        assertEquals(3.286, p1.meanDays(), 0.001);
        assertEquals(5.054, p1.meanNewCalls(), 0.001);
        assertEquals(4, p2.notDrained());
        assertEquals(0.756, p2.meanDays(), 0.001);
        assertEquals(0.262, p2.meanNewCalls(), 0.001);
        // 宽限 24h 比立即封口多持有 5 倍时间:3.29 / 0.59 = 5.58
        assertTrue(p1.meanDays() > p3(rows).meanDays() * 5);
        assertTrue(p1.meanDays() > p2.meanDays());
        assertTrue(p2.meanDays() > p3(rows).meanDays());
    }

    private SealSim.Row p3(List<SealSim.Row> rows) {
        return rows.get(3);
    }

    @Test
    void quietWindowIsAGambleWithADecreasingReturn() {
        List<QuietSim.Row> rows = QuietSim.rows();
        int[] expect = {256, 137, 42, 12, 1, 0};
        for (int i = 0; i < expect.length; i++) {
            assertEquals(expect[i], rows.get(i).premature(), rows.get(i).label());
        }
        // 1h → 6h:窗口 ×6,误关只少了 119 个;30d 才到 0,但那要等 30 天
        assertEquals(25.6, rows.get(0).prematurePct());
        assertEquals(4.2, rows.get(2).prematurePct());
        assertEquals(0.0, rows.get(5).prematurePct());
        assertTrue(rows.get(5).meanSec() > 30 * 86400 - 1);
    }

    @Test
    void perCallLedgerIsBothSaferAndFasterThanWaiting() {
        List<QuietSim.Row> rows = QuietSim.rows();
        QuietSim.Row g4 = rows.get(6);
        QuietSim.Row g5 = rows.get(7);
        assertEquals("G4", g4.code());
        assertEquals(100, g4.premature());
        assertEquals(10.0, g4.prematurePct());
        assertEquals("G5", g5.code());
        assertEquals(0, g5.premature());
        // G4 平均 4.3 分钟,比静默窗 1h(1.3h)还快;G5 只比 G4 多 24 小时
        assertTrue(g4.meanSec() < rows.get(0).meanSec());
        assertEquals(86400.0, g5.meanSec() - g4.meanSec(), 0.01);
        // 静默窗 30 天的平均关闭用时(30 天)是 G5(1 天)的 30 倍
        assertTrue(rows.get(5).meanSec() > 25 * g5.meanSec());
    }

    @Test
    void tombstoneDeletionLeavesALongTail() {
        List<TombstoneSim.Row> rows = TombstoneSim.rows();
        assertEquals(7, rows.size());
        assertEquals(2476, rows.get(0).total());
        // 关完就删:2,476 笔残余全部 404,904 个版本受影响
        assertEquals(0, rows.get(0).caught());
        assertEquals(2476, rows.get(0).lost());
        assertEquals(904, rows.get(0).affectedVersions());
        // 永久保留:一笔不漏
        assertEquals(2476, rows.get(6).caught());
        assertEquals(0, rows.get(6).lost());
        // 留 30 天仍有 566 笔 404、416 个版本受影响;90 天仍有 363 笔 / 295 个版本
        assertEquals(566, rows.get(2).lost());
        assertEquals(416, rows.get(2).affectedVersions());
        assertEquals(363, rows.get(3).lost());
        assertEquals(295, rows.get(3).affectedVersions());
        assertEquals(147, rows.get(4).lost());
        assertEquals(70, rows.get(5).lost());
        // 回调与旧客户端重试在 365 天时已全部接住;365 天之后只剩审计回查
        assertEquals(1229, rows.get(4).cbCaught());
        assertEquals(767, rows.get(4).retryCaught());
        assertTrue(rows.get(4).auditCaught() < rows.get(4).auditTotal());
        // 审计回查在 90 天只接住 141/480
        assertEquals(141, rows.get(3).auditCaught());
        assertEquals(480, rows.get(3).auditTotal());
    }

    @Test
    void tombstoneCurveIsMonotonic() {
        List<TombstoneSim.Row> rows = TombstoneSim.rows();
        for (int i = 1; i < rows.size(); i++) {
            assertTrue(rows.get(i).caught() >= rows.get(i - 1).caught());
        }
    }

    @Test
    void quietSimGroupIsIndependentOfRuleOrder() {
        List<QuietSim.Row> rows = QuietSim.rows();
        assertEquals(8, rows.size());
        assertEquals(Rule.G4_LEDGER.code().substring(0, 2), rows.get(6).code());
        assertEquals(CloseSim.QUIET, rows.get(7).windowSec(), 0.01);
    }
}
