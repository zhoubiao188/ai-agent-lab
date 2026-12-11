package com.example.ctx.model;

/**
 * 一次调用花了多少钱。
 *
 * <p>拆成四项是刻意的:谈判预算的时候,能拿出来说的永远是"缓存省了多少"而不是"总共多少钱"。
 * 一个总数会让所有优化都变成玄学。
 */
public record Cost(Tier tier,
                   long inputTokens,
                   long cachedInputTokens,
                   long outputTokens,
                   double inputYuan,
                   double cachedYuan,
                   double outputYuan) {

    /** 缓存命中部分的输入价折扣,与 PrefixCache 保持一致。 */
    public static final double CACHE_DISCOUNT = 0.10;

    public double total() {
        return inputYuan + cachedYuan + outputYuan;
    }

    /** 缓存省下来的钱 = 命中 token 数 × 原价 × (1 - 折扣)。 */
    public double savedByCache() {
        return cachedInputTokens / 1_000_000.0 * tier.inputPricePerMillion() * (1 - CACHE_DISCOUNT);
    }

    public static Cost of(Tier tier, long inputTokens, long cachedTokens, long outputTokens) {
        long billable = Math.max(0, inputTokens - cachedTokens);
        double in = billable / 1_000_000.0 * tier.inputPricePerMillion();
        double cached = cachedTokens / 1_000_000.0 * tier.inputPricePerMillion() * CACHE_DISCOUNT;
        double out = outputTokens / 1_000_000.0 * tier.outputPricePerMillion();
        return new Cost(tier, inputTokens, cachedTokens, outputTokens, in, cached, out);
    }

    public static Cost zero(Tier tier) {
        return new Cost(tier, 0, 0, 0, 0, 0, 0);
    }

    public Cost plus(Cost other) {
        return new Cost(tier, inputTokens + other.inputTokens,
                cachedInputTokens + other.cachedInputTokens,
                outputTokens + other.outputTokens,
                inputYuan + other.inputYuan,
                cachedYuan + other.cachedYuan,
                outputYuan + other.outputYuan);
    }
}
