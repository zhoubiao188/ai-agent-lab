package com.example.lifecycle.bench;

/**
 * 价格与 token 模型。数字集中在一处,换成你自己账单的量级只需要改这里。
 *
 * <p>沿用 Day 13 同一套口径:输入 12 元/百万 token,缓存命中按 1/10 计,
 * 输出 36 元/百万;助手每轮输出 220 token。单位统一成「元/千轮」。
 *
 * <p>唯一新增的常数是 {@link #HOLD_YUAN_PER_VERSION_DAY}:<b>一个还活着的版本,
 * 每天要花多少钱养它</b>。它不是一个 token 价,它买的是"这个版本的工具执行器
 * 还得部署着、schema 还得注册着、补丁还得跟着打、回归还得跟着跑"。不同团队
 * 差异很大,给一个便于量级比较的默认值,文章里会明确写成假设。
 */
public final class Pricing {

    public static final double INPUT_PER_TOKEN = 0.000012;
    public static final double CACHED_INPUT_PER_TOKEN = 0.0000012;
    public static final double OUTPUT_PER_TOKEN = 0.000036;

    /** 系统提示词 + 行为规范。在工具块后面,工具块一变它就废(Day 13 口径)。 */
    public static final int SYSTEM_TOKENS = 1400;
    /** 每轮助手回复 + 工具结果,历史的增长量。 */
    public static final int TURN_GROWTH = 460;
    public static final int ASSISTANT_TOKENS = 220;
    /** 12 个冻结点工具的 token 数(Day 13:全部 61 个版本字节相同的那一段)。 */
    public static final int FROZEN_TOKENS = 1460;
    /** 会话级工具子集:粘性 20 个工具。 */
    public static final int SUBSET_TOKENS = 1988;
    /** 版本号段自己是定长的 4 个 token(Day 13:版本号必须是个无内容的定长标记)。 */
    public static final int VERSION_TAG_TOKENS = 4;
    /** 每轮工具调用帧等固定开销。 */
    public static final int FRAME_TOKENS = 60;
    /** 历史窗口上限(Day 11 的 5,000 token 上下文预算)。 */
    public static final int HISTORY_CAP = 5000;
    /** 检查点摘要的目标长度:把旧历史压成一段 800 token 的摘要带进新版本。 */
    public static final int CHECKPOINT_TOKENS = 800;
    /** 写一段摘要时助手的输出。 */
    public static final int SUMMARY_OUTPUT_TOKENS = 200;

    /** 持有成本:一个还活着的版本每天 6 元(≈ 0.25 元/小时)。 */
    public static final double HOLD_YUAN_PER_VERSION_DAY = 6.0;

    private Pricing() {
    }

    public static double cost(long uncached, long cached) {
        return uncached * INPUT_PER_TOKEN
                + cached * CACHED_INPUT_PER_TOKEN
                + ASSISTANT_TOKENS * OUTPUT_PER_TOKEN;
    }

    /** 生成检查点摘要的那一次调用:读一遍旧历史(还在缓存里,按命中价)+ 写 200 token 摘要。 */
    public static double summaryCost(long historyTokens) {
        return historyTokens * CACHED_INPUT_PER_TOKEN + SUMMARY_OUTPUT_TOKENS * OUTPUT_PER_TOKEN;
    }

    /** 一轮请求的总 token 数(不含额外迁移调用)。 */
    public static int turnTokens(int historyTokens) {
        return FROZEN_TOKENS + SUBSET_TOKENS + VERSION_TAG_TOKENS
                + SYSTEM_TOKENS + historyTokens + FRAME_TOKENS;
    }
}
