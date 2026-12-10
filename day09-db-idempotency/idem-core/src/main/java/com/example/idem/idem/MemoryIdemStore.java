package com.example.idem.idem;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 应用层判重:先查有没有,没有就执行,执行完写回去。
 *
 * <p>这就是 90% 的"幂等我加了呀"版本 —— Redis `hasKey` / 内存 Map `containsKey`。
 * 它的问题不是写得糙,是**查和写之间有一条缝**:
 *
 * <pre>
 *   if (cache.get(key) == null) {   // ① 此刻确实没有
 *       doWork();                    // ② 这中间别人也查了一次,也是 null
 *       cache.put(key, ...);         // ③ 两个人都写,后写的覆盖先写的
 *   }
 * </pre>
 *
 * <p>①和③之间隔着一次网络往返加上整段业务。并发请求只要落在这段里,就都会通过检查。
 * 多实例部署时更彻底:两个 Pod 各有一份 Map,天生互不可见,连缝都不用找。
 *
 * <p>这个类留在仓库里是为了当对照组,不是给人用的。
 */
public final class MemoryIdemStore implements IdemStore {

    private final Map<String, IdemRecord> cache;
    private final long gapNanos;

    public MemoryIdemStore(long gapMillis) {
        this(new ConcurrentHashMap<>(), gapMillis);
    }

    /** 传入不同的 map,就是两个互不可见的实例(两个 Pod)。 */
    public MemoryIdemStore(Map<String, IdemRecord> cache, long gapMillis) {
        this.cache = cache;
        this.gapNanos = gapMillis * 1_000_000L;
    }

    @Override
    public boolean persistResult() {
        return true;
    }

    @Override
    public Claim tryClaim(String key, String requestHash) {
        IdemRecord existing = cache.get(key);
        if (existing != null) {
            return Claims.classify(existing, requestHash, true);
        }

        pause();
        cache.put(key, new IdemRecord(key, requestHash, IdemState.IN_PROGRESS,
                0, null, System.currentTimeMillis()));
        return new Claim.Granted(key);
    }

    @Override
    public void complete(String key, int code, String body) {
        IdemRecord current = cache.get(key);
        String hash = current == null ? "" : current.requestHash();
        cache.put(key, new IdemRecord(key, hash, IdemState.COMPLETED, code, body,
                System.currentTimeMillis()));
    }

    @Override
    public void fail(String key, int code, String body) {
        IdemRecord current = cache.get(key);
        String hash = current == null ? "" : current.requestHash();
        cache.put(key, new IdemRecord(key, hash, IdemState.FAILED, code, body,
                System.currentTimeMillis()));
    }

    @Override
    public void release(String key) {
        cache.remove(key);
    }

    @Override
    public IdemRecord peek(String key) {
        return cache.get(key);
    }

    private void pause() {
        if (gapNanos <= 0) {
            return;
        }
        long deadline = System.nanoTime() + gapNanos;
        while (System.nanoTime() < deadline) {
            Thread.onSpinWait();
        }
    }
}
