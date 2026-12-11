package com.example.ctx.cache;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 服务商前缀缓存的模拟器。
 *
 * <p>真实机制:同一个 API key 下,如果本次请求的<b>前 N 个 token</b>与最近某次请求逐字节相同,
 * 这部分按缓存价计费(通常是原价的 10%),TTL 一般 5~60 分钟。
 *
 * <p>它带来一个反直觉的约束:<b>缓存是按前缀匹配的,不是按"内容有没有出现过"匹配的</b>。
 * 你把最稳定的 3 千字放在最后,一分钱都省不到 —— 因为前面那个 200 字的时间戳已经把前缀岔开了。
 */
public final class PrefixCache {

    private final Map<String, Long> expiresAt = new ConcurrentHashMap<>();
    private final long ttlMs;
    private long hits;
    private long misses;
    private long missByExpiry;
    private long missByUnknownPrefix;

    public PrefixCache(long ttlMs) {
        this.ttlMs = ttlMs;
    }

    public static PrefixCache withTtlMinutes(long minutes) {
        return new PrefixCache(minutes * 60_000L);
    }

    /** 单会话成本曲线用:一个会话里的前缀不会过期,TTL 取大值把过期因素排除掉。 */
    public static PrefixCache longLived() {
        return new PrefixCache(24 * 3_600_000L);
    }

    /** 命中返回 true。未命中会把这个前缀登记为"下次可用"。 */
    public boolean lookup(String prefixHash, long now) {
        if (prefixHash == null || prefixHash.isBlank()) {
            misses++;
            missByUnknownPrefix++;
            return false;
        }
        Long exp = expiresAt.get(prefixHash);
        if (exp == null) {
            misses++;
            missByUnknownPrefix++;
            expiresAt.put(prefixHash, now + ttlMs);
            return false;
        }
        if (exp < now) {
            misses++;
            missByExpiry++;
            expiresAt.put(prefixHash, now + ttlMs);
            return false;
        }
        hits++;
        // 命中会续期
        expiresAt.put(prefixHash, now + ttlMs);
        return true;
    }

    public long hits() {
        return hits;
    }

    public long misses() {
        return misses;
    }

    public double hitRate() {
        long total = hits + misses;
        return total == 0 ? 0 : (double) hits / total;
    }

    /**
     * 失效构成。这两个数分开看才知道该修什么:
     * 过期 → 调 TTL 或提高请求密度;前缀不认识 → 前缀根本不稳定,修装配顺序。
     */
    public long missByExpiry() {
        return missByExpiry;
    }

    public long missByUnknownPrefix() {
        return missByUnknownPrefix;
    }

    public int trackedPrefixes() {
        return expiresAt.size();
    }

    public void reset() {
        expiresAt.clear();
        hits = 0;
        misses = 0;
        missByExpiry = 0;
        missByUnknownPrefix = 0;
    }
}
