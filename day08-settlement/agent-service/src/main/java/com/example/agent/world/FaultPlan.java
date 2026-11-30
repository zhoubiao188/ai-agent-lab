package com.example.agent.world;

import com.example.settle.saga.ToolResult;

import java.util.HashMap;
import java.util.Map;

/**
 * 按"步骤"注入故障,而不是按调用次数。
 *
 * <p>按次数注入很容易写成"每三次失败一次",那测的是重试,不是补偿。
 * 按步骤注入才能回答:某一步出事,整条链会烂成什么样。
 *
 * <p>另外要区分"抖一下"和"坏了":前者重试就能过,后者重试只是在烧钱。
 */
public final class FaultPlan {

    private final Map<String, FaultMode> byPoint = new HashMap<>();
    private final Map<String, Integer> remaining = new HashMap<>();

    public FaultPlan at(String sagaId, String stepId, FaultMode mode) {
        return at(sagaId, stepId, mode, 1);
    }

    /**
     * @param times 故障还会发生几次。1 = 瞬时(重试可恢复),99 = 持续性故障。
     */
    public FaultPlan at(String sagaId, String stepId, FaultMode mode, int times) {
        String point = sagaId + ":" + stepId;
        byPoint.put(point, mode);
        remaining.put(point, Math.max(1, times));
        return this;
    }

    /** 幂等键里带 sagaId/stepId,故障点因此可以对上。 */
    public synchronized FaultMode modeForKey(String idempotencyKey) {
        String[] parts = idempotencyKey.split(":");
        if (parts.length < 2) {
            return null;
        }
        String point = parts[0] + ":" + ("cmp".equals(parts[1]) && parts.length > 2 ? parts[2] : parts[1]);

        FaultMode mode = byPoint.get(point);
        if (mode == null) {
            return null;
        }
        // 正向故障只打正向调用,补偿故障只打补偿调用,互不串台
        boolean compensation = idempotencyKey.contains(":cmp:");
        if (compensation != (mode == FaultMode.COMPENSATION_FAIL)) {
            return null;
        }
        int left = remaining.getOrDefault(point, 0);
        if (left <= 0) {
            return null;
        }
        remaining.put(point, left - 1);
        return mode;
    }

    public static ToolResult applyShallow(FaultMode mode) {
        return switch (mode) {
            case FAIL_BEFORE -> ToolResult.retryable("上游 503,请求未落地");
            case TIMEOUT_BEFORE -> ToolResult.timeout("读超时 3000ms,未收到响应");
            case TIMEOUT_AFTER -> ToolResult.timeout("读超时 3000ms,响应丢失");
            case FAIL_AFTER -> ToolResult.retryable("网关 502,响应失败");
            case COMPENSATION_FAIL -> ToolResult.retryable("补偿接口 503");
        };
    }
}
