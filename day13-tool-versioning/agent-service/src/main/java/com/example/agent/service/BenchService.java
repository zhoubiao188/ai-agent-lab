package com.example.agent.service;

import com.example.toolver.bench.GrayBench;
import com.example.toolver.bench.Pricing;
import com.example.toolver.bench.RetentionBench;
import com.example.toolver.bench.RolloutBench;
import com.example.toolver.bench.RolloutRow;
import com.example.toolver.bench.Strategy;
import com.example.toolver.bench.WindowBench;
import com.example.toolver.cache.ChainCache;
import com.example.toolver.cache.Seg;
import com.example.toolver.catalog.Change;
import com.example.toolver.catalog.Layout;
import com.example.toolver.catalog.ToolBlock;
import com.example.toolver.catalog.ToolDef;
import com.example.toolver.catalog.VersionScript;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * 把四个实验包装成一次调用。
 *
 * <p>每个实验都是"60 天 × 每天 1 万轮"的量级,跑一遍要几秒 —— 不能让前端每按一次
 * 按钮就等八秒,也不能预先在启动时烤好(冷启动会被 readiness 探针砍掉)。
 * 所以用"首次访问计算 + 结果缓存",并且把单次模拟(前端调参数)与批量表分开:
 * 前者允许任意组合,后者只有固定几档。
 */
@Service
public class BenchService {

    private final VersionScript script = VersionScript.standard();
    private final Map<String, Object> memo = new ConcurrentHashMap<>();

    @SuppressWarnings("unchecked")
    private <T> T once(String key, Supplier<T> supplier) {
        return (T) memo.computeIfAbsent(key, k -> supplier.get());
    }

    public List<RolloutRow> rollout() {
        return once("rollout", RolloutBench::runAll);
    }

    public List<RetentionBench.Row> retention() {
        return once("retention", RetentionBench::run);
    }

    public List<WindowBench.Row> window() {
        return once("window", WindowBench::run);
    }

    public List<GrayBench.Row> gray() {
        return once("gray", GrayBench::run);
    }

    public List<Strategy> ladder() {
        return Strategy.ladder();
    }

    /** 任意参数跑一遍。前端拖滑块用这个,不做缓存 —— 参数是连续的,缓存只会积垃圾。 */
    public RolloutRow simulate(String layout, boolean pin, int batchDays, boolean tombstone,
                               int grayPct, int grayDays) {
        Layout l = Layout.valueOf(layout);
        Strategy st = new Strategy("custom", l, pin, Math.max(1, batchDays), tombstone,
                grayPct, grayDays, "自定义");
        return RolloutBench.run(st);
    }

    public record VersionView(int version, int day, String type, String target, String label,
                              int frozenTokens, int toolTokens, String frozenDigest,
                              int deferred) {
    }

    /** 版本台账:每个版本由哪一次变更产生、冻结点是否被动过、有多少改动被纪律挡下。 */
    public List<VersionView> versions(Layout layout, boolean tombstone) {
        List<Change> changes = script.changes();
        List<VersionView> out = new ArrayList<>(changes.size() + 1);
        ToolBlock v0 = script.block(0, layout, tombstone);
        out.add(new VersionView(0, 0, "BASE", "-", "初始版本",
                v0.frozenTokens(), v0.tokens(), v0.frozenDigest(), 0));
        for (int i = 0; i < changes.size(); i++) {
            Change c = changes.get(i);
            ToolBlock b = script.block(i + 1, layout, tombstone);
            out.add(new VersionView(i + 1, c.day(), c.type().name(), c.targetId(), c.label(),
                    b.frozenTokens(), b.tokens(), b.frozenDigest(),
                    script.deferred(layout, tombstone)));
        }
        return out;
    }

    public record SegView(String key, int tokens, String kind) {
    }

    public record BlockView(int version, String layout, boolean tombstone, int totalTokens,
                            int frozenTokens, String frozenDigest, List<SegView> segments,
                            int commonPrefixWithPrevious) {
    }

    /**
     * 把一个版本的工具块摊开成段,并算出它和上一版的公共前缀。
     *
     * <p>这是前端那个"看前缀"面板的数据源。数字比文字有说服力:点一下版本 +1,
     * 就能看到公共前缀从 9,600 掉到 0,或者只掉 4 个 token。
     */
    public BlockView block(int version, Layout layout, boolean tombstone, long seed, int k) {
        ToolBlock b = script.block(version, layout, tombstone);
        List<ToolDef> subset = b.subset(seed, k);
        List<Seg> head = b.head(subset);
        List<SegView> segs = new ArrayList<>(head.size() + 1);
        for (Seg s : head) {
            segs.add(new SegView(s.key(), s.tokens(), kindOf(s.key())));
        }
        int prefix = 0;
        if (version > 0) {
            ToolBlock prev = script.block(version - 1, layout, tombstone);
            prefix = ChainCache.commonPrefix(prev.head(prev.subset(seed, k)), head);
        }
        return new BlockView(version, layout.name(), tombstone, ChainCache.total(head),
                b.frozenTokens(), b.frozenDigest(), segs, prefix);
    }

    private static String kindOf(String key) {
        if (key.startsWith("ver:")) {
            return "VERSION";
        }
        if (key.contains("-dep")) {
            return "DEPRECATED";
        }
        return "TOOL";
    }

    public double inputPrice() {
        return Pricing.INPUT_PER_TOKEN;
    }
}
