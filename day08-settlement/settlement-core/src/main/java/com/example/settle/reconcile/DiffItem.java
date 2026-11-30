package com.example.settle.reconcile;

import java.math.BigDecimal;

/** 一条差异。带足够的信息让值班的人不用再翻日志。 */
public record DiffItem(DiffType type,
                       String key,
                       String sagaId,
                       String stepId,
                       BigDecimal internalAmount,
                       BigDecimal externalAmount,
                       String detail) {

    public String describe() {
        return type.label() + " " + sagaId + "/" + stepId + " " + detail;
    }
}
