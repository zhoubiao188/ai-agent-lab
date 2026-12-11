package com.example.ctx.bench;

import com.example.ctx.ctx.Policy;
import com.example.ctx.model.Tier;

/**
 * 一组实验配置。
 *
 * @param name        表格里显示的名字
 * @param budgetTokens token 预算
 * @param policy      装配策略
 * @param useCache    是否吃前缀缓存
 * @param prefixNonce 是否在系统提示词里塞一次性追踪号(用来复现"缓存被我们自己弄坏")
 * @param useRouter   是否启用分级路由;关闭时固定用 {@link #fixedTier}
 * @param fixedTier   不路由时用的档位
 */
public record Config(String name, int budgetTokens, Policy policy,
                     boolean useCache, boolean prefixNonce, boolean useRouter, Tier fixedTier) {

    public static Config full(Tier tier) {
        return new Config("C0 全量直塞", Integer.MAX_VALUE, Policy.FULL, false, false, false, tier);
    }

    public static Config tail(int budget, Tier tier) {
        return new Config("C1 尾部截断", budget, Policy.TAIL, false, false, false, tier);
    }

    public static Config priority(int budget, Tier tier) {
        return new Config("C2 分数淘汰", budget, Policy.PRIORITY, false, false, false, tier);
    }

    public static Config summary(int budget, Tier tier) {
        return new Config("C3 淘汰 + 摘要", budget, Policy.PRIORITY_SUMMARY, false, false, false, tier);
    }

    public static Config stablePrefix(int budget, Tier tier) {
        return new Config("C4 稳定前缀 + 缓存", budget, Policy.STABLE_PREFIX, true, false, false, tier);
    }

    public static Config nonce(int budget, Tier tier) {
        return new Config("C5 C4 + 前缀带追踪号", budget, Policy.STABLE_PREFIX, true, true, false, tier);
    }

    public static Config routed(int budget) {
        return new Config("C6 C4 + 分级路由", budget, Policy.STABLE_PREFIX, true, false, true, Tier.LARGE);
    }
}
