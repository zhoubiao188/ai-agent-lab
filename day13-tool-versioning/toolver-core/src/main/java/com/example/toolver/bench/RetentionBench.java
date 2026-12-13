package com.example.toolver.bench;

import com.example.toolver.cache.ChainCache;
import com.example.toolver.cache.Seg;
import com.example.toolver.catalog.Change;
import com.example.toolver.catalog.ChangeType;
import com.example.toolver.catalog.Layout;
import com.example.toolver.catalog.ToolBlock;
import com.example.toolver.catalog.ToolDef;
import com.example.toolver.catalog.VersionScript;
import com.example.toolver.util.Stats;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * 保留率实验:一次变更之后,这个会话的工具块还有多少 token 能按缓存价计费。
 *
 * <p>这是四张表里唯一不需要模拟的一张 —— 它是<b>算出来的</b>,不是跑出来的。
 * 对每一次变更,取"变更前"和"变更后"两个工具块,套上同一个会话的 20 个工具,
 * 求两条段序列的最长公共前缀。这个数就是你的缓存还剩多少。
 *
 * <p>它也是唯一一张"换了模型结论也不变"的表:前缀匹配是字节语义,不是模型行为。
 */
public final class RetentionBench {

    private static final long FIXED_SESSION = 4_242L;

    private RetentionBench() {
    }

    /** 一行:一种变更类型,四种排布下的平均保留率(0~1)。 */
    public record Row(String type, int count, double l0, double l1, double l2, double l3) {
    }

    public static List<Row> run() {
        VersionScript script = VersionScript.standard();
        Layout[] layouts = Layout.values();
        Map<ChangeType, double[]> sums = new EnumMap<>(ChangeType.class);
        Map<ChangeType, Integer> counts = new EnumMap<>(ChangeType.class);

        for (ChangeType t : ChangeType.values()) {
            sums.put(t, new double[layouts.length]);
            counts.put(t, 0);
        }

        for (int i = 1; i <= script.versions(); i++) {
            Change c = script.changes().get(i - 1);
            double[] acc = sums.get(c.type());
            for (int li = 0; li < layouts.length; li++) {
                acc[li] += retention(script, layouts[li], i);
            }
            counts.merge(c.type(), 1, Integer::sum);
        }

        List<Row> out = new ArrayList<>();
        for (ChangeType t : ChangeType.values()) {
            int n = counts.get(t);
            double[] acc = sums.get(t);
            out.add(new Row(t.name(), n,
                    n == 0 ? 0 : Stats.pct(acc[0] / n),
                    n == 0 ? 0 : Stats.pct(acc[1] / n),
                    n == 0 ? 0 : Stats.pct(acc[2] / n),
                    n == 0 ? 0 : Stats.pct(acc[3] / n)));
        }
        return out;
    }

    /** 第 i 次变更(0~1)对"同一个会话的工具块"造成的保留率。 */
    public static double retention(VersionScript script, Layout layout, int i) {
        ToolBlock before = script.block(i - 1, layout, false);
        ToolBlock after = script.block(i, layout, false);
        List<ToolDef> seed = before.subset(FIXED_SESSION, RolloutBench.SUBSET);
        List<Seg> beforeHead = before.head(seed);
        List<Seg> afterHead = after.head(after.resolve(seed.stream().map(ToolDef::id).toList(), seed));
        int total = ChainCache.total(beforeHead);
        if (total == 0) {
            return 1;
        }
        return ChainCache.commonPrefix(beforeHead, afterHead) / (double) total;
    }

    public static String format(List<Row> rows) {
        StringBuilder sb = new StringBuilder();
        sb.append(String.format("%-10s %4s %8s %8s %8s %8s%n", "变更类型", "次数", "L0 版本号前", "L1 版本号尾", "L2 冻结纪律", "L3 弃用尾"));
        for (Row r : rows) {
            sb.append(String.format("%-10s %4d %7.1f%% %7.1f%% %7.1f%% %7.1f%%%n",
                    r.type(), r.count(), r.l0(), r.l1(), r.l2(), r.l3()));
        }
        return sb.toString();
    }
}
