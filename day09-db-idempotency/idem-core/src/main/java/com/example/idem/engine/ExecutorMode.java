package com.example.idem.engine;

/**
 * 五种配置,从最裸的一路加到三道防线齐备。
 * 这不是"功能开关",是评测用的对照组 —— 每一档都要能单独跑出数字来。
 */
public enum ExecutorMode {

    /** 直接写,不判重。永远成功,所以永远看不出来错。 */
    A0_NAIVE("A0 裸执行", false, false, false),

    /** 应用层判重(先查后写)。 */
    A1_MEMORY("A1 内存判重", true, false, false),

    /** 幂等记录用唯一索引,但不存响应体。 */
    A2_UNIQUE_INDEX("A2 唯一索引", true, false, false),

    /** 唯一索引 + 结果持久化:重试拿到和第一次一样的答案。 */
    A3_UNIQUE_RESULT("A3 唯一索引+结果", true, true, false),

    /** 再加状态机 CAS:幂等键挡不住的"不同键同一意图"也挡住了。 */
    A4_FULL("A4 全量防线", true, true, true);

    private final String label;
    private final boolean idempotent;
    private final boolean persistResult;
    private final boolean stateMachine;

    ExecutorMode(String label, boolean idempotent, boolean persistResult, boolean stateMachine) {
        this.label = label;
        this.idempotent = idempotent;
        this.persistResult = persistResult;
        this.stateMachine = stateMachine;
    }

    public String label() {
        return label;
    }

    public boolean idempotent() {
        return idempotent;
    }

    public boolean persistResult() {
        return persistResult;
    }

    public boolean stateMachine() {
        return stateMachine;
    }

    /** A1 用内存判重,其余走数据库。 */
    public boolean memoryStore() {
        return this == A1_MEMORY;
    }
}
