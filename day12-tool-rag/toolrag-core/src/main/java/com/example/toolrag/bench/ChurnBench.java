package com.example.toolrag.bench;

import com.example.toolrag.cache.PrefixCache;
import com.example.toolrag.cache.Seg;
import com.example.toolrag.catalog.ToolCatalog;
import com.example.toolrag.catalog.ToolSpec;
import com.example.toolrag.util.Stats;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * 单独量"工具集变更率"的代价:固定 8 个工具 + 系统提示词,只让第 8 个工具以概率 p 变。
 *
 * <p>这一组实验把所有其它变量都拿掉了 —— 没有检索、没有历史、没有模型 ——
 * 剩下的唯一变量是"前缀有没有变"。结论只有一条:
 * 变更率超过 30% 之后,缓存基本等于没有,成本直奔全价。
 */
public final class ChurnBench {

    private static final int TURNS = 1000;
    private static final double[] RATES = {0.0, 0.05, 0.2, 0.5, 1.0};
    private static final int SLOT = 8;

    private ChurnBench() {
    }

    public static List<ChurnRow> run() {
        ToolCatalog catalog = ToolCatalog.standard();
        List<ChurnRow> rows = new ArrayList<>();
        for (double p : RATES) {
            rows.add(one(p, catalog));
        }
        return rows;
    }

    private static ChurnRow one(double p, ToolCatalog catalog) {
        Random rnd = new Random(20261212L);
        PrefixCache cache = new PrefixCache();
        List<ToolSpec> tools = new ArrayList<>(catalog.tools().subList(0, SLOT));
        int cursor = SLOT;

        double cost = 0;
        long tokens = 0;
        List<Long> latencies = new ArrayList<>();

        for (int turn = 0; turn < TURNS; turn++) {
            if (rnd.nextDouble() < p) {
                // 换掉最后一个工具:变更发生在工具块末尾,但缓存照样从那里断掉。
                tools.set(SLOT - 1, catalog.tools().get(cursor++ % catalog.size()));
            }
            List<Seg> req = new ArrayList<>(SLOT + 2);
            for (ToolSpec t : tools) {
                req.add(new Seg("t:" + t.fingerprint(), t.tokens()));
            }
            req.add(new Seg("sys", Pricing.SYSTEM_TOKENS));
            req.add(new Seg("u:" + turn, 24));

            PrefixCache.Hit hit = cache.lookup(req);
            tokens += hit.totalTokens();
            cost += Pricing.cost(hit.totalTokens(), hit.cachedTokens(), 40);
            latencies.add(Pricing.latency(hit.totalTokens(), hit.cachedTokens(), 0));
            cache.store(req);
        }
        return new ChurnRow(p, Stats.pct(cache.tokenHitRatio()),
                (int) Math.round(tokens / (double) TURNS),
                Stats.round(cost * 1000.0 / TURNS),
                Stats.avgLong(latencies));
    }

    public static String format(List<ChurnRow> rows) {
        StringBuilder sb = new StringBuilder();
        sb.append(String.format("%8s %8s %10s %9s %8s%n", "变更率", "命中%", "平均输入", "元/千轮", "平均ms"));
        for (ChurnRow r : rows) {
            sb.append(String.format("%7.0f%% %7.1f%% %10d %9.1f %8d%n",
                    r.churnRate() * 100, r.cacheHitPct(), r.avgUncachedTokens(), r.costPer1k(), r.avgMs()));
        }
        return sb.toString();
    }
}
