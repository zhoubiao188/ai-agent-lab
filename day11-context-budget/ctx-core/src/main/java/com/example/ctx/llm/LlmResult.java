package com.example.ctx.llm;

import com.example.ctx.ctx.Assembly;
import com.example.ctx.model.Cost;
import com.example.ctx.model.Tier;

/**
 * 一次模型调用的结果。
 *
 * @param failure 失败原因。<b>失败原因必须是可枚举的</b>,否则"成功率下降 8%"这句话无法归因到任何改动
 */
public record LlmResult(boolean success,
                        Failure failure,
                        Tier tier,
                        long inputTokens,
                        long cachedTokens,
                        long outputTokens,
                        double latencyMs,
                        Cost cost,
                        String output) {

    public enum Failure {
        NONE,
        /** 关键证据被淘汰掉了 —— 上下文预算的锅 */
        MISSING_EVIDENCE,
        /** 证据只剩摘要,细节丢了,需要更强模型补 —— 压缩的代价 */
        DEGRADED_EVIDENCE,
        /** 记忆摘要被淘汰,跨轮指代断了 —— 排序权重的锅 */
        MEMORY_LOST,
        /** 模型档位不够 —— 路由的锅 */
        LOW_CAPABILITY,
        /** 上下文超过有效注意力窗口,模型漏掉了中间片段 —— 塞太多的锅 */
        DISTRACTED
    }

    public boolean retryableByEscalation() {
        return failure == Failure.LOW_CAPABILITY || failure == Failure.DEGRADED_EVIDENCE;
    }
}
