package com.example.settle.reconcile;

import java.math.BigDecimal;

/**
 * 从追加日志里推出来的"内部认为发生了什么"。
 *
 * @param status  内部记的结论:成功 / 不确定 / 失败 / 只有意图没有结果
 */
public record InternalRecord(String key,
                             String sagaId,
                             String stepId,
                             String tool,
                             BigDecimal amount,
                             Status status) {

    public enum Status {
        SUCCEEDED,
        UNCERTAIN,
        FAILED,
        /** 只有写前意图,连结果都没有:进程在调用途中死了。 */
        ABSENT
    }
}
