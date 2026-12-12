package com.example.toolrag.cache;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * 前缀缓存模拟器。
 *
 * <p><b>它模拟的是一条最容易被忽略的规则</b>:缓存按"最长公共前缀"命中,
 * 而不是按"整段是否相同"。所以一次工具集变更的代价,取决于变更发生在第几个字节:
 * 工具块在最前面,改一个工具,后面的系统提示词和全部历史都要重新读一遍。
 *
 * <p>这也是为什么"节省 token"和"节省费用"经常是两件事。
 */
public final class PrefixCache {

    /** 真实服务按组织维度保留若干条前缀;这里用 LRU 上限,避免内存无限涨。 */
    private static final int MAX_ENTRIES = 96;

    private final Deque<List<Seg>> entries = new ArrayDeque<>();
    private long lookups;
    private long hits;
    private long cachedTokens;
    private long requestedTokens;

    /** 命中结果。cachedTokens 是能按缓存价计费的部分。 */
    public record Hit(long cachedTokens, long totalTokens, boolean exactPrefix, boolean fullHit) {
        public double hitRatio() {
            return totalTokens == 0 ? 0 : cachedTokens / (double) totalTokens;
        }
    }

    public Hit lookup(List<Seg> request) {
        long total = total(request);
        long best = 0;
        for (List<Seg> entry : entries) {
            best = Math.max(best, commonPrefix(entry, request));
        }
        lookups++;
        requestedTokens += total;
        cachedTokens += best;
        if (best > 0) {
            hits++;
        }
        return new Hit(best, total, best > 0 && best == total, best == total);
    }

    public void store(List<Seg> request) {
        List<Seg> copy = List.copyOf(new ArrayList<>(request));
        entries.addLast(copy);
        while (entries.size() > MAX_ENTRIES) {
            entries.removeFirst();
        }
    }

    public void reset() {
        entries.clear();
        lookups = 0;
        hits = 0;
        cachedTokens = 0;
        requestedTokens = 0;
    }

    public double hitRate() {
        return lookups == 0 ? 0 : hits / (double) lookups;
    }

    public double tokenHitRatio() {
        return requestedTokens == 0 ? 0 : cachedTokens / (double) requestedTokens;
    }

    public long lookups() {
        return lookups;
    }

    public int entries() {
        return entries.size();
    }

    static long total(List<Seg> segs) {
        long sum = 0;
        for (Seg s : segs) {
            sum += s.tokens();
        }
        return sum;
    }

    /**
     * 最长公共前缀的 token 数。
     *
     * <p>段内不做部分匹配 —— 真实实现会做到 token 级,但同一段里 token 差异
     * 只可能来自"工具 schema 的一个字段改了",这种改法本来就不该有缓存收益。
     * 按段对齐会低估命中率一点点,方向不会错。
     */
    static long commonPrefix(List<Seg> a, List<Seg> b) {
        long sum = 0;
        int n = Math.min(a.size(), b.size());
        for (int i = 0; i < n; i++) {
            Seg x = a.get(i);
            Seg y = b.get(i);
            if (!x.key().equals(y.key())) {
                return sum;
            }
            sum += Math.min(x.tokens(), y.tokens());
        }
        return sum;
    }
}
