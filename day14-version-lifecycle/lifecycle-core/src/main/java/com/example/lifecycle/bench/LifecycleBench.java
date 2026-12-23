package com.example.lifecycle.bench;

import com.example.lifecycle.policy.MigrationMode;
import com.example.lifecycle.policy.Policy;
import com.example.lifecycle.util.Stats;

import java.util.ArrayList;
import java.util.List;

/**
 * 三张表,回答三个问题:
 *
 * <p>表 1「寿命阶梯」:靠什么把版本送走 —— 空闲过期、最长寿命、还是什么都不做。<br>
 * 表 2「迁移方式」:被赶走的会话怎么搬家 —— 硬切还是检查点,立即搬还是惰性搬。<br>
 * 表 3「租约扫描」:分布式下 GC 看不到会话,只能看租约 —— 租约设多长。
 */
public final class LifecycleBench {

    private LifecycleBench() {
    }

    /** 表 1:七种寿命策略。基线是所有行都开着 7 天空闲过期 + 回收。 */
    public static final int BASE_TTL = 7 * 24;

    private static volatile List<LifecycleRow> ladderCache;
    private static volatile List<LifecycleRow> migrationCache;
    private static volatile List<LeaseRow> leaseCache;
    private static volatile List<SensitivityRow> sensitivityCache;

    public static List<LifecycleRow> ladder() {
        if (ladderCache == null) {
            ladderCache = computeLadder();
        }
        return ladderCache;
    }

    public static List<LifecycleRow> migration() {
        if (migrationCache == null) {
            migrationCache = computeMigration();
        }
        return migrationCache;
    }

    public static List<LeaseRow> leaseScan() {
        if (leaseCache == null) {
            leaseCache = computeLeaseScan();
        }
        return leaseCache;
    }

    public static List<SensitivityRow> sensitivity(List<LifecycleRow> ladder) {
        if (sensitivityCache == null) {
            sensitivityCache = computeSensitivity(ladder);
        }
        return sensitivityCache;
    }

    private static List<LifecycleRow> computeLadder() {
        int t = BASE_TTL;
        List<Policy> policies = List.of(
                new Policy("P0 只靠空闲过期", t, 0, MigrationMode.CHECKPOINT, true, true, 24, 24, 0),
                new Policy("P1 最长寿命 30d", t, 30 * 24, MigrationMode.CHECKPOINT, true, true, 24, 24, 0),
                new Policy("P2 最长寿命 14d", t, 14 * 24, MigrationMode.CHECKPOINT, true, true, 24, 24, 0),
                new Policy("P3 最长寿命 7d", t, 7 * 24, MigrationMode.CHECKPOINT, true, true, 24, 24, 0),
                new Policy("P4 最长寿命 3d", t, 3 * 24, MigrationMode.CHECKPOINT, true, true, 24, 24, 0),
                new Policy("P5 最长寿命 1d", t, 24, MigrationMode.CHECKPOINT, true, true, 24, 24, 0),
                new Policy("P6 空闲过期 3d", 72, 0, MigrationMode.CHECKPOINT, true, true, 24, 24, 0),
                new Policy("P7 空闲过期 24h", 24, 0, MigrationMode.CHECKPOINT, true, true, 24, 24, 0),
                new Policy("P8 空闲过期 12h", 12, 0, MigrationMode.CHECKPOINT, true, true, 24, 24, 0));
        List<LifecycleRow> out = new ArrayList<>(policies.size());
        for (Policy p : policies) {
            out.add(LifecycleSim.run(p));
        }
        return out;
    }

    /** 表 2:最长寿命固定 3 天,只换迁移方式。 */
    private static List<LifecycleRow> computeMigration() {
        int life = 3 * 24;
        int t = BASE_TTL;
        List<Policy> policies = List.of(
                new Policy("M0 硬切 · 惰性", t, life, MigrationMode.HARD, true, true, 24, 24, 0),
                new Policy("M1 硬切 · 立即", t, life, MigrationMode.HARD, false, true, 24, 24, 0),
                new Policy("M2 检查点 · 惰性", t, life, MigrationMode.CHECKPOINT, true, true, 24, 24, 0),
                new Policy("M3 检查点 · 立即", t, life, MigrationMode.CHECKPOINT, false, true, 24, 24, 0));
        List<LifecycleRow> out = new ArrayList<>(policies.size());
        for (Policy p : policies) {
            out.add(LifecycleSim.run(p));
        }
        return out;
    }

    /** 表 3 的一行:租约扫描。 */
    public record LeaseRow(
            int leaseHours,
            int misReclaims,
            int peakVersions,
            double avgVersions,
            double medianDelayHours,
            double zombieDays,
            double contextKeptPct,
            double totalYuanPerDay,
            double hitPct) {
    }

    /**
     * 表 3:不设空闲过期、不设最长寿命,只靠租约 + GC。
     *
     * <p>这是很多团队真实的起点 ——"会话别乱杀,版本没人用了自然就回收了"。
     * 租约是 GC 唯一能看到的信号:会话每小时续一次,超过租约没续就认为它不保护版本了。
     */
    private static List<LeaseRow> computeLeaseScan() {
        List<LeaseRow> out = new ArrayList<>();
        for (int lease : new int[]{6, 12, 24, 48, 72, 168}) {
            Policy p = new Policy("L" + lease + " 租约 " + lease + "h", BASE_TTL, 3 * 24,
                    MigrationMode.CHECKPOINT, true, true, 24, 24, lease);
            LifecycleSim.Trace t = LifecycleSim.trace(p);
            LifecycleRow r = t.row;
            out.add(new LeaseRow(lease, r.misReclaims(), r.peakVersions(),
                    r.avgVersions(), Stats.round(Stats.median(t.reclaimDelays())),
                    r.zombieDays(), r.contextKeptPct(), r.totalYuanPerDay(), r.hitPct()));
        }
        return out;
    }

    // ---------- 文本表格:测试与接口共用一份,避免"文章里的数字"和"跑出来的"对不上 ----------

    public static String formatLadder(List<LifecycleRow> rows) {
        StringBuilder sb = new StringBuilder();
        sb.append(String.format("%-16s %6s %7s %8s %6s %6s %7s %7s %7s %6s %6s %6s%n",
                "策略", "命中%", "元/千轮", "其中迁移", "迁移/千", "截断", "峰值版", "版本·天", "僵尸·天",
                "持有元/天", "token/天", "合计/天"));
        for (LifecycleRow r : rows) {
            sb.append(String.format("%-16s %5.1f%% %7.2f %8.2f %6.1f %6d %7d %7.0f %7.0f %7.0f %7.0f %7.0f%n",
                    r.name(), r.hitPct(), r.costPer1k(), r.extraPer1k(), r.migrationsPer1k(),
                    r.coldStarts(), r.peakVersions(), r.versionDays(), r.zombieDays(),
                    r.holdYuanPerDay(), r.tokenYuanPerDay(), r.totalYuanPerDay()));
        }
        return sb.toString();
    }

    public static String formatMigration(List<LifecycleRow> rows) {
        StringBuilder sb = new StringBuilder();
        sb.append(String.format("%-16s %8s %8s %8s %8s %6s %8s %7s %7s %7s%n",
                "迁移方式", "迁移/千", "白迁", "迁移元/千", "上下文%", "截断", "峰值版", "token/天", "持有/天", "合计/天"));
        for (LifecycleRow r : rows) {
            sb.append(String.format("%-16s %8.1f %8d %8.2f %7.1f%% %6d %8d %7.0f %7.0f %7.0f%n",
                    r.name(), r.migrationsPer1k(), r.wastedMigrations(), r.extraPer1k(),
                    r.contextKeptPct(), r.coldStarts(), r.peakVersions(), r.tokenYuanPerDay(),
                    r.holdYuanPerDay(), r.totalYuanPerDay()));
        }
        return sb.toString();
    }

    public static String formatLease(List<LeaseRow> rows) {
        StringBuilder sb = new StringBuilder();
        sb.append(String.format("%-8s %8s %8s %8s %8s %8s %8s %8s %7s%n",
                "租约", "误回收", "峰值版", "平均版", "回收延迟h", "僵尸·天", "上下文%", "合计/天", "命中%"));
        for (LeaseRow r : rows) {
            sb.append(String.format("%-8s %8d %8d %8.1f %8.1f %8.0f %7.1f%% %8.0f %6.1f%%%n",
                    r.leaseHours() + "h", r.misReclaims(), r.peakVersions(),
                    r.avgVersions(), r.medianDelayHours(), r.zombieDays(), r.contextKeptPct(),
                    r.totalYuanPerDay(), r.hitPct()));
        }
        return sb.toString();
    }

    /** 表 4 的一行:持有成本假设变了,最优点跑到哪。 */
    public record SensitivityRow(double holdYuanPerVersionDay, String best, double avgVersions,
                                 double tokenYuanPerDay, double totalYuanPerDay) {
    }

    /**
     * 表 4:持有成本假设 × 最该选的寿命。
     *
     * <p>表 1 的"最优在 7d"是拿 6 元/版本·天 的持有成本算出来的。这个数每个团队
     * 都不一样,所以把敏感性摊开:持有成本从 0 到 24 元,最优点怎么移动。只扫
     * 阶梯的前六行(P0~P5,最长寿命这条线),空闲过期那三行不参与。
     */
    private static List<SensitivityRow> computeSensitivity(List<LifecycleRow> ladder) {
        List<SensitivityRow> out = new ArrayList<>();
        for (double hold : new double[]{0, 2, 6, 12, 24}) {
            LifecycleRow best = null;
            double bestTotal = Double.MAX_VALUE;
            for (int i = 0; i < Math.min(6, ladder.size()); i++) {
                LifecycleRow r = ladder.get(i);
                double total = r.tokenYuanPerDay() + r.avgVersions() * hold;
                if (total < bestTotal) {
                    bestTotal = total;
                    best = r;
                }
            }
            if (best != null) {
                out.add(new SensitivityRow(hold, best.name(), best.avgVersions(),
                        best.tokenYuanPerDay(), Stats.round(bestTotal)));
            }
        }
        return out;
    }

    public static String formatSensitivity(List<SensitivityRow> rows) {
        StringBuilder sb = new StringBuilder();
        sb.append(String.format("%-14s %-16s %8s %10s %10s%n",
                "持有元/版本·天", "最优策略", "平均版本", "token元/天", "合计元/天"));
        for (SensitivityRow r : rows) {
            sb.append(String.format("%-14.0f %-16s %8.1f %10.0f %10.0f%n",
                    r.holdYuanPerVersionDay(), r.best(), r.avgVersions(), r.tokenYuanPerDay(),
                    r.totalYuanPerDay()));
        }
        return sb.toString();
    }
}
