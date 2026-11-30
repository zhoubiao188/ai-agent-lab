package com.example.settle.journal;

/** 日志里能出现的事件。补偿和对账都只读这张表,不读业务库。 */
public enum EventType {

    SAGA_STARTED,
    /** 写前意图:还没调用,先记下"我打算做什么"。 */
    INTENT,
    STEP_SUCCEEDED,
    STEP_FAILED,
    STEP_UNCERTAIN,
    COMPENSATION_SUCCEEDED,
    COMPENSATION_FAILED,
    /** 撞上不可逆步骤,补偿到此为止。 */
    IRREVERSIBLE_BOUNDARY,
    SAGA_COMMITTED,
    SAGA_COMPENSATED,
    /** 失败了,但这次配置根本没做补偿 —— 事情停在那儿。 */
    SAGA_ABORTED,
    SAGA_NEEDS_RECONCILE,
    MANUAL_TASK
}
