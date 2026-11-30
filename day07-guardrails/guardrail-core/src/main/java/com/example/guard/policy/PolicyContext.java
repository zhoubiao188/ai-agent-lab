package com.example.guard.policy;

import java.math.BigDecimal;

/**
 * 策略评估的上下文。故意很小:角色 + 本次运行已经花掉的钱。
 *
 * <p>不把整个会话对象传进来,是因为策略必须是纯函数。
 * 一旦策略里能读数据库、调风控,它就没法在单测里被穷举,
 * 而"穷举策略"恰恰是这一层唯一值得信任的验证方式。
 */
public record PolicyContext(String role, BigDecimal runSpent, String actor) {

    public PolicyContext {
        role = role == null || role.isBlank() ? "agent" : role;
        runSpent = runSpent == null ? BigDecimal.ZERO : runSpent;
        actor = actor == null || actor.isBlank() ? "agent" : actor;
    }

    public static PolicyContext of(String role) {
        return new PolicyContext(role, BigDecimal.ZERO, "agent");
    }
}
