package com.example.settle.saga;

/**
 * 一个步骤的四种结局。少了 UNCERTAIN,整套补偿逻辑就是错的。
 */
public enum StepStatus {

    /** 明确成功。 */
    SUCCEEDED,

    /** 明确失败:对方说"我没做"。这种情况下补偿是安全的。 */
    FAILED,

    /**
     * 不确定:超时、连接被重置、调用发出了但没等到响应。
     *
     * <p>对方可能做了,也可能没做。把它当失败去补偿,就可能对一笔真实成功的扣款
     * 再发一次退款 —— 从"少做一件事"升级成"多做一件错事"。
     */
    UNCERTAIN,

    /** 因上游失败被跳过。 */
    SKIPPED
}
