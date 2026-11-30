package com.example.guard.policy;

import java.math.BigDecimal;
import java.util.Set;

/**
 * 一个工具的闸门策略。
 *
 * <p>关键点:策略是"工具 + 额度 + 角色"的三元组,不是一张静态白名单。
 * 同一个退款工具,客服角色单笔 500 以内自动放行,财务角色 5000 以内自动放行,
 * 其余一律挂起等人工审批 —— 这是同一条策略表达的,不是三段 if。
 *
 * @param tool      工具名(必须与注册的工具一致)
 * @param risk      风险等级
 * @param mode      放行模式
 * @param amountArg 金额参数名,ABOVE_LIMIT 模式必填
 * @param autoLimit 自动放行额度上限
 * @param roles     允许调用该工具的角色;空集合表示不限制
 * @param note      给运营看的说明,会出现在前端策略表里
 */
public record ToolPolicy(
        String tool,
        RiskLevel risk,
        Mode mode,
        String amountArg,
        BigDecimal autoLimit,
        Set<String> roles,
        String note) {

    public enum Mode {
        /** 无需审批。只给 READ 用。 */
        NEVER,
        /** 额度内自动放行,超额度挂起审批。 */
        ABOVE_LIMIT,
        /** 不论参数一律审批。资金大额和不可逆操作必须用这个。 */
        ALWAYS
    }

    public ToolPolicy {
        if (tool == null || tool.isBlank()) {
            throw new IllegalArgumentException("tool 不能为空");
        }
        if (risk == null || mode == null) {
            throw new IllegalArgumentException("risk / mode 不能为空");
        }
        if (mode == Mode.ABOVE_LIMIT && (amountArg == null || autoLimit == null)) {
            throw new IllegalArgumentException("ABOVE_LIMIT 必须给出 amountArg 与 autoLimit");
        }
        roles = roles == null ? Set.of() : Set.copyOf(roles);
    }

    public static ToolPolicy readOnly(String tool, String note) {
        return new ToolPolicy(tool, RiskLevel.READ, Mode.NEVER, null, null, Set.of(), note);
    }

    public static ToolPolicy money(String tool, String amountArg, BigDecimal autoLimit, Set<String> roles, String note) {
        return new ToolPolicy(tool, RiskLevel.MONEY, Mode.ABOVE_LIMIT, amountArg, autoLimit, roles, note);
    }

    public static ToolPolicy always(String tool, RiskLevel risk, Set<String> roles, String note) {
        return new ToolPolicy(tool, risk, Mode.ALWAYS, null, null, roles, note);
    }
}
