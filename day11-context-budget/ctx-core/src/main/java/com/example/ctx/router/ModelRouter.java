package com.example.ctx.router;

import com.example.ctx.model.Tier;

/**
 * 分级路由。
 *
 * <p>这不是"智能路由",是一条线性打分 + 两个阈值的规则。写规则的三个理由:
 * <b>可解释</b>(客服问"为什么这个请求用了贵的模型",能给出分数)、
 * <b>可回归</b>(阈值改了,走同一批离线样本,成功率与成本立刻能看到)、
 * <b>不需要额外推理</b>(分类器本身不花钱)。
 *
 * <p>代价是它一定会判错。所以必须配一个"升级重试":判小了的请求,如果返回能力不足的信号,
 * 用高一档重跑一次,并把这个次数记成 {@code escalateRate} —— 路由的真实成本 = 省下的钱 − 升级重试的钱。
 */
public final class ModelRouter {

    private static final double SMALL_BELOW = 14.0;
    private static final double MEDIUM_BELOW = 20.0;

    public Decision decide(RouterFeatures f) {
        double score = score(f);
        Tier tier = score < SMALL_BELOW ? Tier.SMALL : (score < MEDIUM_BELOW ? Tier.MEDIUM : Tier.LARGE);
        return new Decision(tier, round(score), reason(f, score));
    }

    public double score(RouterFeatures f) {
        double s = f.toolCount() * 1.0
                + f.retrievalCount() * 0.45
                + f.turnIndex() * 0.30
                + f.questionChars() * 0.02;
        if (f.hasComplexCue()) {
            s += 1.6;
        }
        return s;
    }

    private String reason(RouterFeatures f, double score) {
        return String.format("工具 %d×1.0 + 召回 %d×0.45 + 轮次 %d×0.30 + 问题 %d×0.02%s = %.1f",
                f.toolCount(), f.retrievalCount(), f.turnIndex(), f.questionChars(),
                f.hasComplexCue() ? " + 复杂线索 1.6" : "", score);
    }

    private static double round(double v) {
        return Math.round(v * 10) / 10.0;
    }

    /**
     * @param tier   选中的档位
     * @param score  打分
     * @param reason 人话版解释,直接放到日志/前端
     */
    public record Decision(Tier tier, double score, String reason) {
    }
}
