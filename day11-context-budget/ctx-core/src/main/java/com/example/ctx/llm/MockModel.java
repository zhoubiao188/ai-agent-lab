package com.example.ctx.llm;

import com.example.ctx.ctx.Assembly;
import com.example.ctx.model.Cost;
import com.example.ctx.model.Tier;

/**
 * 确定性的模型模拟器。
 *
 * <p>它不是"假装有个大模型",而是把三个<b>真实存在的失败机制</b>写成了函数:
 *
 * <p>一、证据缺失:任务要求的检索片段被淘汰 → 必错。这是上下文预算最直接的代价。
 * <p>二、档位不足:真实难度高于模型能力 → 错。这是路由的代价。
 * <p>三、注意力溢出:上下文超过该档位的有效注意力窗口 → 开始漏中间片段。
 * 溢出越多,漏的概率越高,但**不是确定性失败** —— 否则"塞得多"就成了必然错,
 * 而现实是"有时候还行",这种时好时坏才最难排查。
 *
 * <p>随机数由 {@code taskId + tier} 派生,同一个任务跑一万次结论一样,方便回归对比。
 */
public final class MockModel {

    /** 有效注意力窗口的"开始漏"阈值:超过窗口 55% 之后风险上升。 */
    private static final double LEAK_START = 0.55;
    private static final double LEAK_SLOPE = 0.50;

    public LlmResult complete(Task task, Assembly asm, Tier tier, boolean cacheHit) {
        long outputTokens = task.outputTokens();

        // 零、跨轮指代需要的记忆摘要还在不在
        if (task.needsMemory() && asm.presenceOf("mem") != Assembly.Presence.FULL) {
            return fail(task, tier, asm, cacheHit, LlmResult.Failure.MEMORY_LOST, outputTokens);
        }

        // 一、证据是否还在
        boolean degraded = false;
        for (String evidence : task.requiredEvidence()) {
            Assembly.Presence p = asm.presenceOf(evidence);
            if (p == Assembly.Presence.ABSENT) {
                return fail(task, tier, asm, cacheHit, LlmResult.Failure.MISSING_EVIDENCE, outputTokens);
            }
            if (p == Assembly.Presence.DEGRADED) {
                degraded = true;
            }
        }

        // 二、档位是否够
        int requiredCapability = task.difficulty() + (degraded ? 1 : 0);
        if (tier.capability() < requiredCapability) {
            return fail(task, tier, asm, cacheHit,
                    degraded ? LlmResult.Failure.DEGRADED_EVIDENCE : LlmResult.Failure.LOW_CAPABILITY,
                    outputTokens);
        }

        // 三、注意力是否溢出
        double ratio = (double) asm.tokens() / tier.attentionWindow();
        if (ratio > LEAK_START) {
            double p = Math.min(0.45, (ratio - LEAK_START) * LEAK_SLOPE);
            if (uniform(task.id() + "|" + tier.code()) < p) {
                return fail(task, tier, asm, cacheHit, LlmResult.Failure.DISTRACTED, outputTokens);
            }
        }

        long cached = cacheHit ? Math.min(asm.prefixTokens(), asm.tokens()) : 0;
        Cost cost = Cost.of(tier, asm.tokens(), cached, outputTokens);
        return new LlmResult(true, LlmResult.Failure.NONE, tier, asm.tokens(), cached, outputTokens,
                latency(tier, asm.tokens(), outputTokens, cacheHit, task.id()), cost,
                "根据 " + task.requiredEvidence() + " 给出结论(模拟输出)");
    }

    private LlmResult fail(Task task, Tier tier, Assembly asm, boolean cacheHit,
                           LlmResult.Failure failure, long outputTokens) {
        long cached = cacheHit ? Math.min(asm.prefixTokens(), asm.tokens()) : 0;
        // 失败也要付输入的钱,而且照样算延迟 —— 这条在核算成本时最容易被漏掉
        Cost cost = Cost.of(tier, asm.tokens(), cached, outputTokens / 2);
        return new LlmResult(false, failure, tier, asm.tokens(), cached, outputTokens / 2,
                latency(tier, asm.tokens(), outputTokens / 2, cacheHit, task.id()), cost, "");
    }

    /**
     * 延迟模型:基础延迟 + 输入 token 的线性项(预填充是算力密集型)+ 输出 token 的线性项。
     * 缓存命中把预填充那一项打到 40%。
     */
    private double latency(Tier tier, long inputTokens, long outputTokens, boolean cacheHit, String seed) {
        double prefill = cacheHit ? inputTokens * 0.018 : inputTokens * 0.045;
        double decode = outputTokens * 0.06;
        double jitter = 0.92 + 0.16 * uniform(seed + "|lat");
        return (tier.baseLatencyMs() * (cacheHit ? 0.62 : 1.0) + prefill + decode) * jitter;
    }

    /** 由字符串派生 [0,1) 的确定性随机数。用它,而不是 Random,结论才能复现。 */
    static double uniform(String seed) {
        long h = 1125899906842597L;
        for (int i = 0; i < seed.length(); i++) {
            h = 31 * h + seed.charAt(i);
        }
        h ^= (h >>> 33);
        h *= 0xff51afd7ed558ccdL;
        h ^= (h >>> 33);
        return (h >>> 11) / (double) (1L << 53);
    }
}
