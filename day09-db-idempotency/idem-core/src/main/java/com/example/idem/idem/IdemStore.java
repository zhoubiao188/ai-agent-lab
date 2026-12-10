package com.example.idem.idem;

/**
 * 幂等记录存储。
 *
 * <p>接口里有一个 `waitMillis`,是因为「抢占失败」有两种完全不同的处境:
 * 对方**做完了**(直接给结果),和对方**正在做**(等一下再做决定)。
 * 早期版本我在这里直接返回 409,结果是 12 个并发请求里 1 个成功、11 个报错 ——
 * 技术上没错,但用户会看到 11 次"操作失败",然后点 11 次重试。
 */
public interface IdemStore {

    Claim tryClaim(String key, String requestHash);

    void complete(String key, int code, String body);

    void fail(String key, int code, String body);

    /**
     * 释放这个键,让同一次请求可以被安全重试。
     *
     * <p>只有一种情况该用它:**业务明确拒绝了(4xx)**。
     * 这时事情没做、也不会做,把键放掉,用户改完参数可以再来。
     * 5xx 反而不能放 —— 那说明"做了没有"还不确定,放掉就等于允许重复。
     */
    default void release(String key) {
    }

    default IdemRecord peek(String key) {
        return null;
    }

    /** 存不存响应体。false 时"重复"只能回一个 409。 */
    default boolean persistResult() {
        return false;
    }

    /**
     * 抢占,并且在撞上"对方正在做"时短暂等一下。
     *
     * <p>这一等换来的是:12 个并发请求全部拿到同一个 200,而不是 1 个 200 加 11 个 409。
     * 等待有上限,超了就老实承认"还在跑",让客户端带同一个键再来。
     * 上限不能设大 —— 等得越久,连接池越像停车场。
     */
    default Claim tryClaimAndWait(String key, String requestHash, long waitMillis) {
        Claim claim = tryClaim(key, requestHash);
        if (!(claim instanceof Claim.InFlight)) {
            return claim;
        }
        long deadline = System.currentTimeMillis() + waitMillis;
        while (System.currentTimeMillis() < deadline) {
            sleep(1);
            IdemRecord record = peek(key);
            if (record == null) {
                return tryClaim(key, requestHash);
            }
            if (record.state() != IdemState.IN_PROGRESS) {
                return Claims.classify(record, requestHash, persistResult());
            }
        }
        return claim;
    }

    static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
