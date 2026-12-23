package com.example.lifecycle.cache;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 块级前缀缓存:内容寻址 + 按 token 容量 LRU(Day 13 的同款地基)。
 *
 * <p>只保留理解本篇需要的那条规则:<b>命中按"从第 0 个字节开始的最长公共前缀"算</b>,
 * 返回的是<b>上一次</b>缓存住的 token 数 —— 历史块每轮都在变长,这轮新增的那 460
 * 个 token 还是要按原价付。
 */
public final class ChainCache {

    private final long capacityTokens;
    private final LinkedHashMap<String, Integer> blocks;
    private long used;
    private long accesses;
    private long hits;

    public ChainCache(long capacityTokens) {
        this.capacityTokens = capacityTokens;
        this.blocks = new LinkedHashMap<>(1 << 16, 0.75f, true);
    }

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
        if (used > capacityTokens) {
            var it = blocks.entrySet().iterator();
            while (used > capacityTokens && it.hasNext()) {
                Map.Entry<String, Integer> e = it.next();
                used -= e.getValue();
                it.remove();
            }
        }
        return -1;
    }

    public double hitRate() {
        return accesses == 0 ? 0 : hits / (double) accesses;
    }

    public long usedTokens() {
        return used;
    }

    public long accesses() {
        return accesses;
    }
}
