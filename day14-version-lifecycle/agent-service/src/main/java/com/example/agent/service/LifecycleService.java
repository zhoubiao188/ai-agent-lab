package com.example.agent.service;

import com.example.lifecycle.bench.LifecycleBench;
import com.example.lifecycle.bench.LifecycleRow;
import com.example.lifecycle.bench.LifecycleSim;
import com.example.lifecycle.bench.Pricing;
import com.example.lifecycle.policy.MigrationMode;
import com.example.lifecycle.policy.Policy;
import com.example.lifecycle.workload.Workload;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 把实验包成一次调用。每个实验是"90 天 × 每小时 417 轮"的量级,跑一遍几秒 ——
 * 不能每次刷新页面都重算,所以首次访问计算 + 结果缓存(与 Day 13 同一套做法)。
 */
@Service
public class LifecycleService {

    /** 版本台账里可以选的几档策略(timeline 接口用)。 */
    private static final Map<String, Policy> NAMED = new LinkedHashMap<>();

    static {
        NAMED.put("P0", new Policy("P0 只靠空闲过期", 168, 0, MigrationMode.CHECKPOINT, true, true, 24, 24, 0));
        NAMED.put("P3", new Policy("P3 最长寿命 7d", 168, 168, MigrationMode.CHECKPOINT, true, true, 24, 24, 0));
        NAMED.put("P4", new Policy("P4 最长寿命 3d", 168, 72, MigrationMode.CHECKPOINT, true, true, 24, 24, 0));
        NAMED.put("P5", new Policy("P5 最长寿命 1d", 168, 24, MigrationMode.CHECKPOINT, true, true, 24, 24, 0));
    }

    public List<LifecycleRow> ladder() {
        return LifecycleBench.ladder();
    }

    public List<LifecycleRow> migration() {
        return LifecycleBench.migration();
    }

    public List<LifecycleBench.LeaseRow> lease() {
        return LifecycleBench.leaseScan();
    }

    public List<LifecycleBench.SensitivityRow> sensitivity() {
        return LifecycleBench.sensitivity(LifecycleBench.ladder());
    }

    public Map<String, Object> assumptions() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("days", Workload.DAYS);
        m.put("warmupDays", Workload.WARMUP_DAYS);
        m.put("measureDays", LifecycleSim.MEASURE_DAYS);
        m.put("sessionSlots", Workload.LIVE);
        m.put("versions", Workload.VERSIONS);
        m.put("turnProbPerHour", Workload.TURN_PROB);
        m.put("pShort", Workload.P_SHORT);
        m.put("pMid", Workload.P_MID);
        m.put("inputYuanPerMillion", Pricing.INPUT_PER_TOKEN * 1_000_000);
        m.put("cachedInputYuanPerMillion", Pricing.CACHED_INPUT_PER_TOKEN * 1_000_000);
        m.put("outputYuanPerMillion", Pricing.OUTPUT_PER_TOKEN * 1_000_000);
        m.put("holdYuanPerVersionDay", Pricing.HOLD_YUAN_PER_VERSION_DAY);
        m.put("frozenTokens", Pricing.FROZEN_TOKENS);
        m.put("subsetTokens", Pricing.SUBSET_TOKENS);
        m.put("systemTokens", Pricing.SYSTEM_TOKENS);
        m.put("checkpointTokens", Pricing.CHECKPOINT_TOKENS);
        m.put("historyCap", Pricing.HISTORY_CAP);
        return m;
    }

    public record VersionView(int version, int releasedHour, int peakPins, int migratedOut,
                              Integer firstZeroHour, Integer lastActiveHour, Integer reclaimedHour,
                              Integer lifeHours) {
    }

    public record Timeline(String key, String policy, LifecycleRow row, List<VersionView> versions) {
    }

    /** 某个策略下每个版本的一生:发布、峰值 pin、迁移出去多少、什么时候归零、什么时候被回收。 */
    public Timeline timeline(String key) {
        Policy p = NAMED.get(key.toUpperCase());
        if (p == null) {
            p = NAMED.get("P3");
            key = "P3";
        }
        LifecycleSim.Trace t = LifecycleSim.trace(p);
        List<VersionView> views = new ArrayList<>();
        for (int v = 1; v <= t.versions(); v++) {
            Integer life = t.reclaimedHour[v] >= 0 ? t.reclaimedHour[v] - t.releasedHour[v] : null;
            views.add(new VersionView(v, t.releasedHour[v], t.peakPins[v], t.migratedOut[v],
                    nn(t.firstZeroHour[v]), nn(t.lastActiveHour[v]), nn(t.reclaimedHour[v]), life));
        }
        return new Timeline(key, p.name(), t.row, views);
    }

    private static Integer nn(int v) {
        return v < 0 ? null : v;
    }

    /** 前端拖滑块调参用:不缓存,参数是连续的。 */
    public LifecycleRow simulate(int idleTtlHours, int maxLifetimeHours, String migration, boolean lazy,
                                 boolean gc, int graceHours, int rollbackHours, int leaseHours) {
        MigrationMode mode = "HARD".equalsIgnoreCase(migration) ? MigrationMode.HARD : MigrationMode.CHECKPOINT;
        Policy p = new Policy("自定义", Math.max(0, idleTtlHours), Math.max(0, maxLifetimeHours), mode, lazy,
                gc, Math.max(0, graceHours), Math.max(0, rollbackHours), Math.max(0, leaseHours));
        return LifecycleSim.run(p);
    }
}
