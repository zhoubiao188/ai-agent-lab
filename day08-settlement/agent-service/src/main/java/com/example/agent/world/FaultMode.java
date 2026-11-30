package com.example.agent.world;

/** 注入的故障。四种,少一种评测就不成立。 */
public enum FaultMode {

    /** 明确失败,动作没发生。补偿它是安全的。 */
    FAIL_BEFORE,

    /** 动作发生了,但调用方拿到 5xx。最阴险:看起来失败,其实钱扣了。 */
    FAIL_AFTER,

    /** 动作发生了,调用方超时。不知道成没成。 */
    TIMEOUT_AFTER,

    /** 动作没发生,调用方超时。也不知道成没成 —— 和上一种在调用方看来一模一样。 */
    TIMEOUT_BEFORE,

    /** 补偿动作失败。 */
    COMPENSATION_FAIL
}
