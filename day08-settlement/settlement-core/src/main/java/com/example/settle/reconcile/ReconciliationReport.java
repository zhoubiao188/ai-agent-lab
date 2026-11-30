package com.example.settle.reconcile;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * 一次对账的结果。
 *
 * @param gap 内部账面 - 外部实收。为正说明系统少记了钱(外面已经动了,里面没记),
 *            为负说明系统多记了钱(记了成功,外面查无此笔)。
 */
public record ReconciliationReport(List<DiffItem> items,
                                   Map<DiffType, Integer> counts,
                                   BigDecimal internalTotal,
                                   BigDecimal externalTotal) {

    public BigDecimal gap() {
        return internalTotal.subtract(externalTotal);
    }

    public int total() {
        return items.size();
    }

    public int healable() {
        return (int) items.stream().filter(i -> i.type().autoHealable()).count();
    }

    public int manual() {
        return total() - healable();
    }

    public int count(DiffType type) {
        return counts.getOrDefault(type, 0);
    }
}
