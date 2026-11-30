package com.example.settle.saga;

import java.util.Map;

/**
 * 工具调用的一次返回。
 *
 * <p>注意 TIMEOUT 和 RETRYABLE_ERROR 是两回事:
 * 前者不知道对方做没做,后者知道对方没做。合并成"失败"是最常见的 bug 来源。
 */
public record ToolResult(State state, Map<String, Object> payload, String message) {

    public enum State {
        /** 对方明确成功。 */
        OK,
        /** 对方明确失败且可重试(限流、5xx)。 */
        RETRYABLE_ERROR,
        /** 对方明确失败且不可重试(参数错、业务拒绝)。 */
        FATAL_ERROR,
        /** 叫了没答应:不知道对方做没做。 */
        TIMEOUT
    }

    public static ToolResult ok(Map<String, Object> payload) {
        return new ToolResult(State.OK, payload == null ? Map.of() : Map.copyOf(payload), "");
    }

    public static ToolResult retryable(String message) {
        return new ToolResult(State.RETRYABLE_ERROR, Map.of(), message);
    }

    public static ToolResult fatal(String message) {
        return new ToolResult(State.FATAL_ERROR, Map.of(), message);
    }

    public static ToolResult timeout(String message) {
        return new ToolResult(State.TIMEOUT, Map.of(), message);
    }

    public boolean ok() {
        return state == State.OK;
    }
}
