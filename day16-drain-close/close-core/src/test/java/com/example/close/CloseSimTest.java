package com.example.close;

import com.example.close.domain.Rule;
import com.example.close.domain.Shape;
import com.example.close.domain.Verdict;
import com.example.close.sim.CloseSim;
import com.example.close.sim.QuietSim;
import com.example.close.sim.SealSim;
import com.example.close.sim.TombstoneSim;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 表 1:六档判空口径 × 1,000 个待回收版本。 */
class CloseSimTest {

    @Test
    void stratifiedShapesAddUpTo1000() {
        int[] cnt = new int[Shape.values().length];
        for (int i = 0; i < CloseSim.EPISODES; i++) {
            cnt[CloseSim.shapeOf(i).ordinal()]++;
        }
        assertEquals(120, cnt[Shape.K0_DONE.ordinal()]);
        assertEquals(100, cnt[Shape.K1_QUEUED.ordinal()]);
        assertEquals(150, cnt[Shape.K2_RUNNING.ordinal()]);
        assertEquals(130, cnt[Shape.K3_ZOMBIE.ordinal()]);
        assertEquals(180, cnt[Shape.K4_UNKNOWN.ordinal()]);
        assertEquals(220, cnt[Shape.K5_CALLBACK.ordinal()]);
        assertEquals(100, cnt[Shape.K6_UNRECORDED.ordinal()]);
    }

    @Test
    void queueOnlyMissesEverythingPickedUp() {
        List<CloseSim.MatrixRow> rows = CloseSim.matrix();
        CloseSim.MatrixRow g0 = rows.get(0);
        assertEquals("G0", g0.code());
        assertEquals(880, g0.premature());
        assertEquals(120, g0.safe());
        assertEquals(0, g0.hung());
        assertEquals("K1 100 · K2 150 · K3 130 · K4 180 · K5 220 · K6 100", g0.forms());
    }

    @Test
    void leaseTableMissesZombiesCallbacksAndUncertain() {
        CloseSim.MatrixRow g1 = CloseSim.matrix().get(1);
        assertEquals(630, g1.premature());
        assertEquals(370, g1.safe());
        assertEquals("K3 130 · K4 180 · K5 220 · K6 100", g1.forms());
    }

    @Test
    void waitingForCallbacksHangsOnLostCallbacks() {
        CloseSim.MatrixRow g2 = CloseSim.matrix().get(2);
        assertEquals(410, g2.premature());
        assertEquals(571, g2.safe());
        // 22% × 10% 的回调永久丢失 → 19 个版本永远等不到归零
        assertEquals(19, g2.hung());
        assertEquals("K3 130 · K4 180 · K6 100", g2.forms());
    }

    @Test
    void twoReconcileQueriesStillMissLateZombies() {
        CloseSim.MatrixRow g3 = CloseSim.matrix().get(3);
        assertEquals(194, g3.premature());
        assertEquals(806, g3.safe());
        assertEquals(0, g3.hung());
        assertEquals("K3 85 · K4 8 · K5 1 · K6 100", g3.forms());
    }

    @Test
    void perCallLedgerFixesReconcileButNotUnrecordedCalls() {
        CloseSim.MatrixRow g4 = CloseSim.matrix().get(4);
        assertEquals(100, g4.premature());
        assertEquals(900, g4.safe());
        assertEquals("K6 100", g4.forms());
        // 逐笔销账不是更慢,是更快:比等回调(G2)和重查两次(G3)都短
        CloseSim.MatrixRow g2 = CloseSim.matrix().get(2);
        CloseSim.MatrixRow g3 = CloseSim.matrix().get(3);
        assertTrue(g4.meanSec() < g2.meanSec());
        assertTrue(g4.meanSec() < g3.meanSec());
    }

    @Test
    void intentBeforeSendPlusQuietWindowClosesEverything() {
        CloseSim.MatrixRow g5 = CloseSim.matrix().get(5);
        assertEquals(0, g5.premature());
        assertEquals(1000, g5.safe());
        assertEquals(0, g5.hung());
        // 代价是多等 24 小时:G5 = G4 + 86400
        assertEquals(86400.0, g5.meanSec() - CloseSim.matrix().get(4).meanSec(), 0.01);
    }

    @Test
    void everyRowAccountsForAllThousandVersions() {
        for (CloseSim.MatrixRow r : CloseSim.matrix()) {
            assertEquals(1000, r.premature() + r.safe() + r.hung(), r.code());
        }
    }

    @Test
    void runsAreDeterministic() {
        List<CloseSim.MatrixRow> a = CloseSim.matrix();
        List<CloseSim.MatrixRow> b = CloseSim.matrix();
        for (int i = 0; i < a.size(); i++) {
            assertEquals(a.get(i), b.get(i));
        }
    }

    @Test
    void replayExplainsZombieUnderReconcileVersusLedger() {
        // 找一个 K3 的版本号
        int idx = -1;
        for (int i = 0; i < CloseSim.EPISODES; i++) {
            if (CloseSim.shapeOf(i) == Shape.K3_ZOMBIE) {
                idx = i;
                break;
            }
        }
        assertTrue(idx >= 0);
        CloseSim.ReplayResult bad = CloseSim.replay(idx, Shape.K3_ZOMBIE, Rule.G3_RECONCILE);
        assertEquals(Verdict.PREMATURE.name(), bad.verdict());
        assertTrue(bad.trace().stream().anyMatch(l -> l.contains("查无此单")));
        assertTrue(bad.trace().stream().anyMatch(l -> l.contains("误关")));

        CloseSim.ReplayResult good = CloseSim.replay(idx, Shape.K3_ZOMBIE, Rule.G4_LEDGER);
        assertEquals(Verdict.SAFE.name(), good.verdict());
        assertTrue(good.trace().stream().anyMatch(l -> l.contains("同键重放")));
    }

    @Test
    void replayShowsLostCallbackHangingForever() {
        boolean checked = false;
        for (int i = 0; i < CloseSim.EPISODES && !checked; i++) {
            if (CloseSim.shapeOf(i) == Shape.K5_CALLBACK && CloseSim.draw(i).cbLost()) {
                CloseSim.ReplayResult r = CloseSim.replay(i, Shape.K5_CALLBACK, Rule.G2_CALLBACK);
                assertEquals(Verdict.HUNG.name(), r.verdict());
                assertTrue(r.trace().stream().anyMatch(l -> l.contains("永远不是 0")));
                checked = true;
            }
        }
        assertTrue(checked, "至少有一个回调丢失的 K5 版本");
    }

    @Test
    void replayShowsQueuedCallLeavingQueueTooEarlyUnderG0() {
        int idx = -1;
        for (int i = 0; i < CloseSim.EPISODES; i++) {
            if (CloseSim.shapeOf(i) == Shape.K1_QUEUED) {
                idx = i;
                break;
            }
        }
        assertTrue(idx >= 0);
        CloseSim.ReplayResult r = CloseSim.replay(idx, Shape.K1_QUEUED, Rule.G0_QUEUE);
        assertEquals(Verdict.PREMATURE.name(), r.verdict());
        assertTrue(r.trace().stream().anyMatch(l -> l.contains("被取走")));
        // 取走那一刻队列就空了,但拿到终态还要再等 work 秒
        assertTrue(r.closeSec() < r.missedAt());
    }

    @Test
    void replayShowsUnrecordedCallSurvivingEveryLedgerRuleButG5() {
        int idx = -1;
        for (int i = 0; i < CloseSim.EPISODES; i++) {
            if (CloseSim.shapeOf(i) == Shape.K6_UNRECORDED) {
                idx = i;
                break;
            }
        }
        assertTrue(idx >= 0);
        for (Rule r : Rule.values()) {
            CloseSim.ReplayResult res = CloseSim.replay(idx, Shape.K6_UNRECORDED, r);
            if (r == Rule.G5_INTENT) {
                assertEquals(Verdict.SAFE.name(), res.verdict());
            } else {
                assertEquals(Verdict.PREMATURE.name(), res.verdict(), r.code());
            }
        }
    }

    @Test
    void replayNeverClosesBeforeZero() {
        for (int i = 0; i < 200; i++) {
            for (Rule r : Rule.values()) {
                CloseSim.Outcome o = CloseSim.eval(i, CloseSim.shapeOf(i), r);
                assertFalse(o.closeSec() < 0);
            }
        }
    }

    @Test
    void fourTablesAllPrint() {
        assertFalse(CloseSim.formatMatrix(CloseSim.matrix()).isBlank());
        assertFalse(SealSim.format(SealSim.rows()).isBlank());
        assertFalse(QuietSim.format(QuietSim.rows()).isBlank());
        assertFalse(TombstoneSim.format(TombstoneSim.rows()).isBlank());
    }
}
