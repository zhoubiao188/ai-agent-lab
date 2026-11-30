package com.example.agent.engine;

import java.util.Map;

/**
 * 一条实时事件。前端的审批卡片不是"每 2 秒轮询一次"拿到的,
 * 而是这条流推过去的 —— 挂起执行时,人需要在秒级看到卡片,否则 Agent 就在那儿干等。
 */
public record RunEvent(long seq, long at, String type, Map<String, Object> payload) {
}
