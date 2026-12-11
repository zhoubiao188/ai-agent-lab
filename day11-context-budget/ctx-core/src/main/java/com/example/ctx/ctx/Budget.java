package com.example.ctx.ctx;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 一次调用的 token 预算。
 *
 * <p>预算 ≠ 模型窗口。模型窗口是"塞得进去",预算是"塞进去还能答对"。
 * 实测的有效注意力窗口通常只有厂商公布值的 1/5 ~ 1/10,所以预算应该按
 * {@code Tier.attentionWindow()} 的 50%~70% 来定,而不是按 context window 定。
 *
 * <p>{@code kindCaps} 是每类片段的天花板。没有它,检索一次召回 40 条就能把
 * 交互历史和工具 Schema 全挤出去 —— 这是 RAG 上线后最典型的一种回归。
 */
public record Budget(int maxTokens, Map<Kind, Integer> kindCaps) {

    public Budget {
        if (maxTokens <= 0) {
            throw new IllegalArgumentException("maxTokens 必须为正: " + maxTokens);
        }
        kindCaps = Map.copyOf(kindCaps == null ? Map.of() : kindCaps);
    }

    public static Budget of(int maxTokens) {
        Map<Kind, Integer> caps = new LinkedHashMap<>();
        caps.put(Kind.SYSTEM, 1_200);
        caps.put(Kind.TOOL_SCHEMA, 2_000);
        caps.put(Kind.MEMORY, 600);
        caps.put(Kind.RETRIEVAL, (int) (maxTokens * 0.45));
        caps.put(Kind.TURN, (int) (maxTokens * 0.40));
        caps.put(Kind.SCRATCH, (int) (maxTokens * 0.10));
        return new Budget(maxTokens, caps);
    }

    /** 不设分类上限,只看总量 —— 用来做对照实验。 */
    public static Budget flat(int maxTokens) {
        return new Budget(maxTokens, Map.of());
    }

    public int capOf(Kind kind) {
        return kindCaps.getOrDefault(kind, maxTokens);
    }
}
