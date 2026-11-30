package com.example.settle.reconcile;

/**
 * 对账能发现的六类差异。前四类是账账,后两类是账实。
 */
public enum DiffType {

    /** 外部有钱,内部没有成功记录 —— "钱出去了,系统不知道"。最危险的一类。 */
    GHOST_ENTRY("外部有、内部无", true),

    /** 内部说成功,外部查不到 —— "系统以为扣了,其实没扣"。 */
    LOST_ENTRY("内部有、外部无", false),

    /** 同一个幂等键在外部出现多次 —— 幂等键没传下去。 */
    DUPLICATE_ENTRY("同键多笔", false),

    /** 金额对不上。 */
    AMOUNT_MISMATCH("金额不符", false),

    /** 钱动了,订单状态没动 —— 标题里那个"钱出去了订单没改"。 */
    STATE_DRIFT("账实不符", true),

    /** 只有意图没有结果,外部也没有 —— 等于没发生,清理即可。 */
    ORPHAN_INTENT("空意图", true);

    private final String label;
    private final boolean autoHealable;

    DiffType(String label, boolean autoHealable) {
        this.label = label;
        this.autoHealable = autoHealable;
    }

    public String label() {
        return label;
    }

    /** 能否自动修。不能修的不是"以后再说",是要立刻进人工队列。 */
    public boolean autoHealable() {
        return autoHealable;
    }
}
