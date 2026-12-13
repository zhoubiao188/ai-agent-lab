package com.example.toolver.cache;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 块级前缀缓存:内容寻址 + 按 token 容量 LRU。
 *
 * <p>这是真实前缀缓存的行为:<b>按"从第 0 个字节开始连续多少个字节完全一样"命中</b>,
 * 而不是"两个请求像不像"。所以一个块的 key 变了,它后面的一切都不可达 ——
 * 哪怕后面的块本身还在缓存里躺着。
 *
 * <p>容量用 token 数而不是条数,因为缓存占的是 KV 显存,不是记录数。一个
 * 6,000 活会话的系统,光工具块 + 历史就要几十 M token,这才是版本化真正的成本项:
 * <b>你要同时在缓存里养活 N 个版本的工具块。</b>
 */
public final class ChainCache {

    private final long capacityTokens;
    private final LinkedHashMap<String, Integer> blocks;
    private long used;
    private long evictions;
    private long accesses;
    private long hits;

    public ChainCache(long capacityTokens) {
        this.capacityTokens = capacityTokens;
        this.blocks = new LinkedHashMap<>(4096, 0.75f, true);
    }

    /**
     * 访问一个块。
     *
     * @param key    段的 key(内容指纹)
     * @param tokens 它现在的大小(历史块每轮会变长)
     * @return 命中时返回<b>之前</b>缓存住的 token 数;未命中返回 -1。
     *         注意返回的是旧大小:新增的那部分这轮还是要付原价。
     */
    public int access(String key, int tokens) {
        accesses++;
        Integer prev = blocks.get(key);
        if (prev != null) {
            hits++;
            if (prev != tokens) {
                used += tokens - prev;
                blocks.put(key, tokens);
            }
            return prev;
        }
        blocks.put(key, tokens);
        used += tokens;
        evict();
        return -1;
    }

    private void evict() {
        if (used <= capacityTokens) {
            return;
        }
        Iterator<Map.Entry<String, Integer>> it = blocks.entrySet().iterator();
        while (used > capacityTokens && it.hasNext()) {
            Map.Entry<String, Integer> e = it.next();
            used -= e.getValue();
            it.remove();
            evictions++;
        }
    }

    public void reset() {
        blocks.clear();
        used = 0;
        evictions = 0;
        accesses = 0;
        hits = 0;
    }

    public double hitRate() {
        return accesses == 0 ? 0 : hits / (double) accesses;
    }

    public long usedTokens() {
        return used;
    }

    public long evictions() {
        return evictions;
    }

    public long capacity() {
        return capacityTokens;
    }

    /**
     * 两个段序列的最长公共前缀 token 数。文章里"保留率"那张表用的就是它:
     * 一次变更之后,你这个会话的工具块还有多少 token 能按缓存价计费。
     */
    public static int commonPrefix(java.util.List<Seg> a, java.util.List<Seg> b) {
        int sum = 0;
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

    public static int total(java.util.List<Seg> segs) {
        int sum = 0;
        for (Seg s : segs) {
            sum += s.tokens();
        }
        return sum;
    }
}
