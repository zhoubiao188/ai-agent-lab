package com.example.toolrag.bench;

/**
 * 价格与延迟模型。所有数字都写在一处,方便你按自己账单改。
 *
 * <p>取一个"中等价位主力模型"的量级:输入 12 元/百万 token,
 * 缓存命中的输入按 1/10 计(主流厂商都是 0.1x),输出 36 元/百万。
 * 这决定了文章的结论单位是「元/千轮」,不是"省了百分之多少 token"。
 */
public final class Pricing {

    public static final double INPUT_PER_TOKEN = 0.000012;
    public static final double CACHED_INPUT_PER_TOKEN = 0.0000012;
    public static final double OUTPUT_PER_TOKEN = 0.000036;

    /** 系统提示词 + 行为规范,固定 1400 token。 */
    public static final int SYSTEM_TOKENS = 1400;
    /** 每轮助手回复,固定 220 token。 */
    public static final int ASSISTANT_TOKENS = 220;

    private Pricing() {
    }

    public static double cost(long totalTokens, long cachedTokens, int outputTokens) {
        long uncached = Math.max(0, totalTokens - cachedTokens);
        return uncached * INPUT_PER_TOKEN
                + cachedTokens * CACHED_INPUT_PER_TOKEN
                + outputTokens * OUTPUT_PER_TOKEN;
    }

    /**
     * 延迟拆成三段:固定开销 + 预填充(与未命中 token 成正比)+ 解码。
     * 缓存命中不只是省钱,预填充也快十倍 —— 这条经常被忽略。
     */
    public static long latency(long totalTokens, long cachedTokens, int retries) {
        long uncached = Math.max(0, totalTokens - cachedTokens);
        double ms = 260 + uncached * 0.055 + cachedTokens * 0.006 + 380;
        if (retries > 0) {
            ms += 120 + 0.6 * ms;
        }
        return Math.round(ms);
    }

    public static double yuanPerThousandTurns(double cost, int turns) {
        return turns == 0 ? 0 : cost * 1000.0 / turns;
    }
}
