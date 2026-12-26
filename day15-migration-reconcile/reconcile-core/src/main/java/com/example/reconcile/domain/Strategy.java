package com.example.reconcile.domain;

/**
 * 五档迁移配置,从"只带摘要"到"单写栅栏",每加一档只多做一件事。
 *
 * <p>rank 用来判断某一档是否包含某个能力(>= 即包含),不要把顺序调乱。
 */
public enum Strategy {
    C0_SUMMARY("C0", "摘要直搬", 0, "Day14 检查点:历史压成摘要,不带在途调用"),
    C1_MANIFEST("C1", "清单·原键盲重放", 1, "交班单带在途清单与原始幂等键,但不查账直接重放"),
    C2_LOOKUP("C2", "原键·先查后放", 2, "到岸先按原键 / 业务单号查账本,再决定放不放"),
    C3_ADAPTER("C3", "契约适配 + 遗留排空", 3, "单位换算;无法映射或已下线的走旧契约排空通道"),
    C4_FENCED("C4", "单一归属栅栏", 4, "会话槽位 epoch 抢占,同一个移交给出的恢复权只认一个恢复者");

    private final String code;
    private final String label;
    private final int rank;
    private final String desc;

    Strategy(String code, String label, int rank, String desc) {
        this.code = code;
        this.label = label;
        this.rank = rank;
        this.desc = desc;
    }

    public String code() {
        return code;
    }

    public String label() {
        return label;
    }

    public String desc() {
        return desc;
    }

    public int rank() {
        return rank;
    }

    public boolean atLeast(Strategy other) {
        return rank >= other.rank;
    }
}
