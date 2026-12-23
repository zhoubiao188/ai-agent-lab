package com.example.lifecycle;

import com.example.lifecycle.bench.LifecycleBench;
import com.example.lifecycle.bench.LifecycleRow;
import com.example.lifecycle.bench.LifecycleSim;
import com.example.lifecycle.policy.MigrationMode;
import com.example.lifecycle.policy.Policy;
import com.example.lifecycle.util.Stats;
import com.example.lifecycle.workload.Workload;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 17 个用例,锁死文章里的每一条结论。
 *
 * <p>这些断言不是"跑通就行",每一条都对应正文里的一句话。有人想改结论,
 * 先得让它们红。
 */
class LifecycleTest {

    private static final int MEASURED_TURNS = 599_859;

    @Test
    @DisplayName("1、工作负载:60 天测量窗 60 万轮,每天 1 万轮")
    void workloadIsTenThousandTurnsPerDay() {
        Workload.Data w = Workload.sessions();
        assertEquals(MEASURED_TURNS, w.measuredTurns());
        assertEquals(9_998, Math.round(w.measuredTurns() / 60.0), "每天约 1 万轮:60 天 599,859 轮");
        assertEquals(88_473, w.specs.size());
        long total = 0;
        for (int h = 0; h < Workload.HOURS; h++) {
            total += w.turnsByHour[h];
        }
        assertEquals(899_361, total);
    }

    @Test
    @DisplayName("2、所有策略回放同一份回合流:轮数完全相同,才可比")
    void everyPolicySeesTheSameTurns() {
        List<LifecycleRow> ladder = LifecycleBench.ladder();
        for (LifecycleRow r : ladder) {
            assertEquals(MEASURED_TURNS, r.turns(), r.name());
        }
        for (LifecycleRow r : LifecycleBench.migration()) {
            assertEquals(MEASURED_TURNS, r.turns(), r.name());
        }
    }

    @Test
    @DisplayName("3、不设寿命:60 个新版本一个都回收不掉,僵尸 3208 版本·天")
    void withoutMaxLifetimeNothingIsEverReclaimed() {
        LifecycleRow p0 = LifecycleBench.ladder().get(0);
        assertEquals(90, p0.peakVersions());
        assertEquals(0, p0.migrations());
        assertTrue(p0.zombieDays() > 3000, "僵尸版本·天应超过 3000,实际 " + p0.zombieDays());
        assertEquals(0, p0.misReclaims());
    }

    @Test
    @DisplayName("4、空闲过期 3 天:还是回收不掉 —— 长任务每 14 小时说一次话,永远续着")
    void idleTtlAloneCannotKillZombieVersions() {
        LifecycleRow p6 = LifecycleBench.ladder().get(6);
        assertEquals(90, p6.peakVersions(), "空闲过期 3d 时峰值版本数仍应是 90");
        assertTrue(p6.zombieDays() > 3000);
        assertTrue(p6.coldStarts() > 0, "应有少量回合被空闲过期截断");
    }

    @Test
    @DisplayName("5、空闲过期 24h 能杀掉长任务,但 16% 的回合被拦腰截断")
    void shortIdleTtlTruncatesTooManyTurns() {
        LifecycleRow p7 = LifecycleBench.ladder().get(7);
        assertTrue(p7.peakVersions() < 25, "峰值版本应掉到 25 以下,实际 " + p7.peakVersions());
        assertTrue(p7.coldStarts() > 90_000, "截断回合应超过 9 万,实际 " + p7.coldStarts());
        assertTrue(p7.coldStarts() * 100.0 / MEASURED_TURNS > 15.0);
    }

    @Test
    @DisplayName("6、最长寿命越短,峰值版本越少:39 > 23 > 16 > 12 > 10")
    void shorterLifetimeMeansFewerVersions() {
        List<LifecycleRow> l = LifecycleBench.ladder();
        int[] peaks = {l.get(1).peakVersions(), l.get(2).peakVersions(), l.get(3).peakVersions(),
                l.get(4).peakVersions(), l.get(5).peakVersions()};
        for (int i = 1; i < peaks.length; i++) {
            assertTrue(peaks[i] < peaks[i - 1], "峰值版本应严格递减:" + java.util.Arrays.toString(peaks));
        }
        assertEquals(39, peaks[0]);
        assertEquals(10, peaks[4]);
    }

    @Test
    @DisplayName("7、迁移次数随最长寿命缩短而上升:4.5 < 15.6 < 46.1 < 128.7 < 336.2 次/千轮")
    void shorterLifetimeMeansMoreMigrations() {
        List<LifecycleRow> l = LifecycleBench.ladder();
        double[] m = {l.get(1).migrationsPer1k(), l.get(2).migrationsPer1k(), l.get(3).migrationsPer1k(),
                l.get(4).migrationsPer1k(), l.get(5).migrationsPer1k()};
        for (int i = 1; i < m.length; i++) {
            assertTrue(m[i] > m[i - 1], "迁移次数应递增:" + java.util.Arrays.toString(m));
        }
        assertEquals(4.491, m[0], 0.001);
        assertEquals(336.2, m[4], 0.1);
    }

    @Test
    @DisplayName("8、账单有一个最优寿命:7 天(365 元/天 < 不回收 602,也 < 1 天的 461)")
    void thereIsASweetSpotAtSevenDays() {
        List<LifecycleRow> l = LifecycleBench.ladder();
        LifecycleRow best = l.get(0);
        for (int i = 1; i <= 5; i++) {
            if (l.get(i).totalYuanPerDay() < best.totalYuanPerDay()) {
                best = l.get(i);
            }
        }
        assertEquals("P3 最长寿命 7d", best.name());
        assertTrue(best.totalYuanPerDay() < l.get(0).totalYuanPerDay() * 0.65);
        assertTrue(best.totalYuanPerDay() < l.get(5).totalYuanPerDay());
        assertEquals(364.955, best.totalYuanPerDay(), 0.01);
    }

    @Test
    @DisplayName("9、7 天寿命的迁移账单很轻:迁移成本 < 1 元/千轮,命中率仍 > 87%")
    void migrationIsCheapAtSevenDays() {
        LifecycleRow p3 = LifecycleBench.ladder().get(3);
        assertTrue(p3.extraPer1k() < 1.0, "迁移成本 " + p3.extraPer1k());
        assertTrue(p3.hitPct() > 87.0, "命中率 " + p3.hitPct());
        assertEquals(0.593, p3.extraPer1k(), 0.001);
    }

    @Test
    @DisplayName("10、最优寿命由持有成本决定:持有 0 元选不回收,12 元选 3 天")
    void optimumFollowsTheHoldingCost() {
        List<LifecycleRow> ladder = LifecycleBench.ladder();
        List<LifecycleBench.SensitivityRow> s = LifecycleBench.sensitivity(ladder);
        assertEquals("P0 只靠空闲过期", s.get(0).best());
        assertEquals("P3 最长寿命 7d", s.get(2).best());
        assertEquals("P4 最长寿命 3d", s.get(3).best());
        assertEquals("P4 最长寿命 3d", s.get(4).best());
    }

    @Test
    @DisplayName("11、硬切丢光上下文,检查点保留 26% 的旧历史")
    void checkpointKeepsContextHardCutDoesNot() {
        List<LifecycleRow> m = LifecycleBench.migration();
        assertEquals(0.0, m.get(0).contextKeptPct());
        assertTrue(m.get(2).contextKeptPct() > 25.0, "检查点保留率 " + m.get(2).contextKeptPct());
        assertEquals(m.get(0).migrations(), m.get(2).migrations(), "同样寿命下,两种迁移方式次数相同");
    }

    @Test
    @DisplayName("12、立即迁移一半以上是白迁:118,096 次迁移对象已经不会再说话")
    void eagerMigrationIsMostlyWasted() {
        List<LifecycleRow> m = LifecycleBench.migration();
        for (int i : new int[]{1, 3}) {
            LifecycleRow r = m.get(i);
            assertTrue(r.wastedMigrations() > r.migrations() / 2,
                    r.name() + " 白迁 " + r.wastedMigrations() + " / " + r.migrations());
            assertEquals(118_096, r.wastedMigrations());
        }
    }

    @Test
    @DisplayName("13、立即迁移比惰性迁移贵:硬切 433 > 347,检查点 507 > 378(元/天)")
    void eagerMigrationCostsMoreThanLazy() {
        List<LifecycleRow> m = LifecycleBench.migration();
        assertTrue(m.get(1).totalYuanPerDay() > m.get(0).totalYuanPerDay() + 50);
        assertTrue(m.get(3).totalYuanPerDay() > m.get(2).totalYuanPerDay() + 100);
        // 立即迁移只换来更少的并存版本(5 vs 12)
        assertEquals(5, m.get(1).peakVersions());
        assertEquals(12, m.get(0).peakVersions());
    }

    @Test
    @DisplayName("14、租约越短误回收越多:4454 > 2926 > 1282 > 231 > 48 > 0")
    void shorterLeaseMeansMoreMisReclaims() {
        List<LifecycleBench.LeaseRow> rows = LifecycleBench.leaseScan();
        for (int i = 1; i < rows.size(); i++) {
            assertTrue(rows.get(i).misReclaims() < rows.get(i - 1).misReclaims(),
                    "误回收应随租约变长严格下降");
        }
        assertEquals(4454, rows.get(0).misReclaims());
        assertEquals(0, rows.get(5).misReclaims());
    }

    @Test
    @DisplayName("15、租约长短不影响回收延迟:全是 25 小时(宽限期 24 + 1)")
    void reclaimDelayIsGovernedByGraceNotLease() {
        for (LifecycleBench.LeaseRow r : LifecycleBench.leaseScan()) {
            assertEquals(25.0, r.medianDelayHours(), "lease=" + r.leaseHours());
        }
    }

    @Test
    @DisplayName("16、租约 168h 换来的不是更干净的系统:12 个并存版本、292 僵尸版本·天")
    void longLeaseBringsZombieVersionsBack() {
        List<LifecycleBench.LeaseRow> rows = LifecycleBench.leaseScan();
        LifecycleBench.LeaseRow l168 = rows.get(5);
        assertEquals(12, l168.peakVersions());
        assertTrue(l168.zombieDays() > 200, "僵尸版本·天 " + l168.zombieDays());
        assertTrue(rows.get(0).zombieDays() == 0.0, "6h 租约下僵尸版本被回收干净");
        // 租约 6h 省下的持有成本(31 元/天 vs 71 元/天),拿 4454 次强制迁移换的
        assertTrue(rows.get(0).totalYuanPerDay() < rows.get(5).totalYuanPerDay());
    }

    @Test
    @DisplayName("17、版本寿命 ≈ 最长寿命 + 空闲过期 + 2 天:7d 版本实测平均活 380 小时")
    void versionLifeIsLifetimePlusIdleTtl() {
        LifecycleSim.Trace t = LifecycleSim.trace(
                new Policy("P3", 168, 168, MigrationMode.CHECKPOINT, true, true, 24, 24, 0));
        List<Double> lives = new java.util.ArrayList<>();
        for (int v = 31; v <= 75; v++) {
            assertTrue(t.reclaimedHour[v] >= 0, "v" + v + " 应该已经被回收");
            lives.add((double) (t.reclaimedHour[v] - t.releasedHour[v]));
        }
        double avg = lives.stream().mapToDouble(Double::doubleValue).average().orElse(0);
        assertTrue(avg > 370 && avg < 390, "平均寿命 " + avg + "h");
        assertEquals(380.133, avg, 0.01);
    }
}
