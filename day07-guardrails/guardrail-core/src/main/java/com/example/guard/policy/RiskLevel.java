package com.example.guard.policy;

/**
 * 工具风险等级。
 *
 * <p>等级不是给 UI 上色的,它决定"默认怎么处理":
 * 越往上,自动放行的门槛越高,策略缺失时越倾向于拒绝。
 */
public enum RiskLevel {

    /** 只读:查订单、查库存。参数错最多是查不到,不会改状态。 */
    READ(0, "只读"),

    /** 写入:发通知、改配置。错误可回滚,但会留下痕迹。 */
    WRITE(1, "写入"),

    /** 资金:退款、转账、发券。错误直接等于损失。 */
    MONEY(2, "资金"),

    /** 不可逆:删客户、删账套、批量清理。没有"回滚"这个选项。 */
    DESTRUCTIVE(3, "不可逆");

    private final int weight;
    private final String label;

    RiskLevel(int weight, String label) {
        this.weight = weight;
        this.label = label;
    }

    public int weight() {
        return weight;
    }

    public String label() {
        return label;
    }

    public boolean atLeast(RiskLevel other) {
        return this.weight >= other.weight;
    }
}
