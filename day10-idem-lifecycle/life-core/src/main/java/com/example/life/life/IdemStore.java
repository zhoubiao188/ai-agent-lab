package com.example.life.life;

/**
 * 幂等存储。接口刻意把「热」和「冷」都藏进去,调用方不需要知道
 * 一条记录现在躺在哪张表里 —— 但它必须知道**重放可能没有响应体**。
 */
public interface IdemStore {

    Claim tryClaim(String key, String requestHash, long nowMillis);

    void complete(String key, int code, String body, String resourceId, long nowMillis);

    void fail(String key, int code, String body, long nowMillis);

    /** 业务拒绝(4xx)时放掉键,允许用户改完再来。 */
    void release(String key);

    /** 清扫:热转冷、冷到期删除、长时间 IN_PROGRESS 回收。 */
    SweepResult sweep(long nowMillis);

    long hotRows();

    long archiveRows();

    record SweepResult(long archived, long purgedHot, long purgedArchive, long reclaimedInflight) {
    }
}
