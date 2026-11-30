package com.example.settle.reconcile;

/**
 * 自愈动作要落到的那个"真实世界"。
 *
 * <p>对账器只负责算差异,不负责改数据 —— 这样它可以被反复跑,
 * 而不用担心"跑两次改两遍"。
 */
public interface HealingTarget {

    /** 补记:外部确实成功了,把内部台账补上。 */
    void backfillEntry(DiffItem item);

    /** 把业务状态推到和钱一致(幂等:已经是目标状态就什么都不做)。 */
    void applyBusinessStatus(DiffItem item);

    /** 关掉一条没产生任何结果的意图。 */
    void closeIntent(DiffItem item);
}
