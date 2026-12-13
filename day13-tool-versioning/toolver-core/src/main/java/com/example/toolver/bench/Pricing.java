package com.example.toolver.bench;

/**
 * 价格与延迟模型。数字集中在一处,方便按自己账单改。
 *
 * <p>取"中等价位主力模型"的量级:输入 12 元/百万 token,缓存命中按 1/10 计,
 * 输出 36 元/百万。结论单位是「元/千轮」,不是"省了百分之多少 token" ——
 * 后者在版本化这个话题里几乎没有意义,因为你要省的东西是"重读一遍历史"。
 */
public final class Pricing {

    public static final double INPUT_PER_TOKEN = 0.000012;
    public static final double CACHED_INPUT_PER_TOKEN = 0.0000012;
    public static final double OUTPUT_PER_TOKEN = 0.000036;

    /** 系统提示词 + 行为规范,固定 1,400 token。它在工具块后面,所以工具块一变它就废。 */
    public static final int SYSTEM_TOKENS = 1400;
    /** 每轮助手回复 + 工具结果,固定 460 token,也是历史的增长量。 */
    public static final int TURN_GROWTH = 460;
    public static final int ASSISTANT_TOKENS = 220;

    private Pricing() {
    }

    public static double cost(long uncached, long cached) {
        return uncached * INPUT_PER_TOKEN
                + cached * CACHED_INPUT_PER_TOKEN
                + ASSISTANT_TOKENS * OUTPUT_PER_TOKEN;
    }

    /**
     * 延迟:固定开销 + 预填充(与未命中 token 成正比)+ 解码。
     * 缓存命中不只是省钱,预填充也快十倍 —— 版本化的收益有一半在这里。
     */
    public static long latency(long uncached, long cached) {
        double ms = 240 + uncached * 0.055 + cached * 0.006 + 360;
        return Math.round(ms);
    }
}
