package com.example.reconcile.engine;

/**
 * 到岸对账查询超时了怎么办(表 2 的自变量)。
 *
 * <p>账本查询本身也会超时/抖动。超时不是错误,是一个必须显式表态的分支:
 * 当它"没发生"会重复扣款,当它"发生了"会静默丢单,挂起会卡住会话,
 * 重查和同键兜底是两种把三者都压下去的手段。
 */
public enum QueryPolicy {
    P0_TIMEOUT_AS_NOT_APPLIED("P0", "超时当未执行·照常重放", "重复"),
    P1_TIMEOUT_AS_APPLIED("P1", "超时当已执行·跳过", "丢单"),
    P2_HOLD("P2", "立即挂起转人工", "挂起"),
    P3_RETRY_HOLD("P3", "退避重查 2 次→仍超时挂起", "挂起"),
    P4_RETRY_SAME_KEY("P4", "退避重查 2 次→仍超时同键兜底(无键挂起)", "少量挂起");

    private final String code;
    private final String label;
    private final String shape;

    QueryPolicy(String code, String label, String shape) {
        this.code = code;
        this.label = label;
        this.shape = shape;
    }

    public String code() {
        return code;
    }

    public String label() {
        return label;
    }

    /** 这个策略出错时的主要形态。 */
    public String shape() {
        return shape;
    }

    public boolean retries() {
        return this == P3_RETRY_HOLD || this == P4_RETRY_SAME_KEY;
    }
}
