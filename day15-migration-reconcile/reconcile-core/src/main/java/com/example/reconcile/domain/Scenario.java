package com.example.reconcile.domain;

/**
 * 七类"迁移发生时那笔在途调用"的状态。每个场景是一个可复现的地面真相:
 * 迁移之后,我们确切知道这笔调用当初有没有生效、台账里还记不记得它、
 * 新版本的契约变没变、移交消息会被消费几次。
 */
public enum Scenario {
    S1("已扣未确认", Drift.NONE, true, true, "charge", 1200, 1, true),
    S2("已发未决·已生效", Drift.NONE, true, true, "charge", 1200, 1, true),
    S3("已发未决·未生效", Drift.NONE, false, true, "charge", 1200, 1, true),
    S4("已成·台账记录丢失", Drift.NONE, true, false, "charge", 1200, 1, true),
    S5("单位漂移·未生效", Drift.UNIT, false, true, "charge", 1200, 1, true),
    S6("工具下线·未生效", Drift.REMOVED, false, true, "charge", 1200, 1, true),
    S7("下线工具·移交重投×2", Drift.REMOVED, false, true, "issue_credit", 1200, 2, false);

    private final String label;
    private final Drift drift;
    private final boolean applied;
    private final boolean recordPresent;
    private final String tool;
    private final long amountCents;
    private final int resumes;
    private final boolean idemCapable;

    Scenario(String label, Drift drift, boolean applied, boolean recordPresent,
             String tool, long amountCents, int resumes, boolean idemCapable) {
        this.label = label;
        this.drift = drift;
        this.applied = applied;
        this.recordPresent = recordPresent;
        this.tool = tool;
        this.amountCents = amountCents;
        this.resumes = resumes;
        this.idemCapable = idemCapable;
    }

    public String label() {
        return label;
    }

    public Drift drift() {
        return drift;
    }

    /** 迁移之前,这笔扣款在地面真相里是否已经生效。 */
    public boolean applied() {
        return applied;
    }

    /** 交班单/在途台账里是否还留着这条记录。S4 就是记录先丢了。 */
    public boolean recordPresent() {
        return recordPresent;
    }

    public String tool() {
        return tool;
    }

    public long amountCents() {
        return amountCents;
    }

    /** 同一份移交被消费几次(重复投递 / 回滚期两个恢复者)。 */
    public int resumes() {
        return resumes;
    }

    /** 工具/接口是否支持幂等键。老发券接口不支持,只能按单号查"发过没有"。 */
    public boolean idemCapable() {
        return idemCapable;
    }
}
