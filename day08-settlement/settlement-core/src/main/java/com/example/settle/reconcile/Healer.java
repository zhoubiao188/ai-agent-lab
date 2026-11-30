package com.example.settle.reconcile;

import java.util.ArrayList;
import java.util.List;

/**
 * 只修"修错了也不会更糟"的那几类。
 *
 * <p>判断标准很简单:修的动作是不是幂等、是不是只补记录不改钱。
 * 多扣的钱不能自动退 —— 因为"多扣"和"两个真实订单"在数据上长得一模一样。
 */
public final class Healer {

    private final HealingTarget target;

    public Healer(HealingTarget target) {
        this.target = target;
    }

    public Result apply(ReconciliationReport report) {
        int healed = 0;
        List<DiffItem> manual = new ArrayList<>();
        for (DiffItem item : report.items()) {
            switch (item.type()) {
                case GHOST_ENTRY -> {
                    target.backfillEntry(item);
                    target.applyBusinessStatus(item);
                    healed++;
                }
                case STATE_DRIFT -> {
                    target.applyBusinessStatus(item);
                    healed++;
                }
                case ORPHAN_INTENT -> {
                    target.closeIntent(item);
                    healed++;
                }
                default -> manual.add(item);
            }
        }
        return new Result(healed, manual);
    }

    public record Result(int healed, List<DiffItem> manual) {
    }
}
