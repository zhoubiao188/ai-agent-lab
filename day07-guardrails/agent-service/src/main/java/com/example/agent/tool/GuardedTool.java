package com.example.agent.tool;

import com.example.guard.policy.RiskLevel;

import java.util.Map;

/**
 * 一个可被 Agent 调用的工具。
 *
 * <p>接口里没有"是否危险"这种布尔值,只有风险等级。
 * 因为真正要表达的不是"危险/不危险",而是"危险到什么程度、谁来担"。
 */
public interface GuardedTool {

    String name();

    RiskLevel risk();

    Map<String, Object> execute(Map<String, Object> args);
}
