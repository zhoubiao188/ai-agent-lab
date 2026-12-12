package com.example.toolrag.plan;

import java.util.List;

/**
 * 七种工具集装载策略。
 *
 * <p>这不是"从坏到好"的排行榜。T0 和 T1 是故意的对照组:
 * T0 代表"全给最安全"的直觉,T1 代表"检索最省钱"的直觉,两个都错,
 * 而且错在不同地方 —— 只跑最好的那一行,你不知道自己省下的是什么。
 */
public record PlanConfig(String name, Mode mode, int k) {

    public enum Mode {
        /** T0 全量注入:240 个工具全给,顺序固定。 */
        FULL,
        /** T1 按相关度排序的 top-K:集合小,但每轮顺序都在变。 */
        RAG_SCORE,
        /** T2 top-K + 按 id 排序:集合一样时顺序也一模一样。 */
        RAG_STABLE,
        /** T3 T2 + 缺失重试。 */
        RAG_STABLE_RETRY,
        /** T4 核心集 + top-K:核心永远在工具块最前面。 */
        CORE_STABLE,
        /** T5 T4 + 缺失重试。 */
        CORE_STABLE_RETRY,
        /** T6 T5 + 会话粘性:证据不够强就整轮沿用上一轮。 */
        CORE_STICKY_RETRY
    }

    public boolean full() {
        return mode == Mode.FULL;
    }

    public boolean useCore() {
        return mode == Mode.CORE_STABLE || mode == Mode.CORE_STABLE_RETRY
                || mode == Mode.CORE_STICKY_RETRY;
    }

    public boolean stableOrder() {
        return mode != Mode.RAG_SCORE;
    }

    public boolean sticky() {
        return mode == Mode.CORE_STICKY_RETRY;
    }

    public boolean retryOnMiss() {
        return mode == Mode.RAG_STABLE_RETRY || mode == Mode.CORE_STABLE_RETRY
                || mode == Mode.CORE_STICKY_RETRY;
    }

    public static List<PlanConfig> matrix() {
        return List.of(
                new PlanConfig("T0 全量注入(240,固定序)", Mode.FULL, 0),
                new PlanConfig("T1 top8 按分数排", Mode.RAG_SCORE, 8),
                new PlanConfig("T2 top8 按 id 排", Mode.RAG_STABLE, 8),
                new PlanConfig("T3 T2 + 缺失重试", Mode.RAG_STABLE_RETRY, 8),
                new PlanConfig("T4 核心12 + top6", Mode.CORE_STABLE, 6),
                new PlanConfig("T5 T4 + 缺失重试", Mode.CORE_STABLE_RETRY, 6),
                new PlanConfig("T6 T5 + 会话粘性", Mode.CORE_STICKY_RETRY, 6));
    }
}
