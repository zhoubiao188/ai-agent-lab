package com.example.ctx.model;

/**
 * 模型档位。
 *
 * <p>这里刻意只放三档 —— 真实项目里再多的档位最后都会退化成三档:
 * 便宜但只能干粗活、贵但什么都能干、以及"说不清该用哪个时"的中间档。
 *
 * <p>价格单位是 <b>元 / 百万 token</b>,按 2024~2025 年国内主流 API 的量级取:
 * 小模型输入 0.5 元、大模型输入 30 元,差 60 倍。这个倍数就是"路由"这件事全部的价值来源。
 */
public enum Tier {

    /** 小模型:便宜、快、上下文窗口小,只适合单点事实查询。 */
    SMALL("small", 1, 0.5, 2.0, 240, 4_800),

    /** 中模型:主力档,适合大多数多步任务。 */
    MEDIUM("medium", 2, 4.0, 16.0, 620, 6_500),

    /** 大模型:贵、慢、窗口大,复杂归因/多工具编排才用得上。 */
    LARGE("large", 3, 30.0, 120.0, 1_350, 9_000);

    private final String code;
    private final int capability;
    private final double inputPricePerMillion;
    private final double outputPricePerMillion;
    private final int baseLatencyMs;

    /**
     * 「注意力窗口」。不是厂商公布的 context window,而是这套系统里实测出来的
     * <b>有效注意力</b>:塞超过这个量,模型开始漏掉中间的关键片段。
     *
     * <p>把它和 context window 混为一谈,是上下文预算这件事最常见的错误前提。
     */
    private final int attentionWindow;

    Tier(String code, int capability, double inputPricePerMillion, double outputPricePerMillion,
         int baseLatencyMs, int attentionWindow) {
        this.code = code;
        this.capability = capability;
        this.inputPricePerMillion = inputPricePerMillion;
        this.outputPricePerMillion = outputPricePerMillion;
        this.baseLatencyMs = baseLatencyMs;
        this.attentionWindow = attentionWindow;
    }

    public String code() {
        return code;
    }

    public int capability() {
        return capability;
    }

    public double inputPricePerMillion() {
        return inputPricePerMillion;
    }

    public double outputPricePerMillion() {
        return outputPricePerMillion;
    }

    public int baseLatencyMs() {
        return baseLatencyMs;
    }

    public int attentionWindow() {
        return attentionWindow;
    }

    /** 升一档。路由判定不足时用它兜底。 */
    public Tier up() {
        return switch (this) {
            case SMALL -> MEDIUM;
            case MEDIUM, LARGE -> LARGE;
        };
    }

    public boolean atLeast(Tier other) {
        return capability >= other.capability;
    }

    @Override
    public String toString() {
        return code;
    }
}
