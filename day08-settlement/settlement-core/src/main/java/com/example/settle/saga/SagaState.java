package com.example.settle.saga;

/** Saga 的最终状态。只有四种,不要发明第五种。 */
public enum SagaState {

    /** 全部步骤成功。 */
    COMMITTED,

    /** 失败后完整回滚,业务上等于没发生。 */
    COMPENSATED,

    /** 撞上不可逆步骤,只能靠人工收尾。 */
    MANUAL_REQUIRED,

    /** 停在不确定态(通常是钱已经出去了),等对账给结论。 */
    NEEDS_RECONCILE
}
