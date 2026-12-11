package com.example.ctx.bench;

import com.example.ctx.cache.PrefixCache;
import com.example.ctx.llm.LlmResult;
import com.example.ctx.llm.Task;
import com.example.ctx.llm.TaskCorpus;
import com.example.ctx.model.Tier;
import com.example.ctx.router.ModelRouter;

import java.util.ArrayList;
import java.util.List;

/**
 * 装配实验:同一批上下文,七种装配配置。
 *
 * <p>七个配置不是"从坏到好"的排序,其中有两个是故意做坏的 ——
 * 尾部截断、以及"在系统提示词里塞追踪号"。对照组比结论重要:
 * 如果只跑最好的那个配置,你永远不知道自己省下的钱是从哪儿来的。
 */
public final class ContextBench {

    public static final int TASKS = 200;
    public static final long SEED = 20261211L;
    private static final int BUDGET = 2_800;

    private ContextBench() {
    }

    public static List<ContextRow> runAll() {
        List<Task> tasks = TaskCorpus.generate(TASKS, SEED);
        List<ContextRow> rows = new ArrayList<>();
        rows.add(runOne(Config.full(Tier.LARGE), tasks));
        rows.add(runOne(Config.tail(BUDGET, Tier.LARGE), tasks));
        rows.add(runOne(Config.priority(BUDGET, Tier.LARGE), tasks));
        rows.add(runOne(Config.summary(BUDGET, Tier.LARGE), tasks));
        rows.add(runOne(Config.stablePrefix(BUDGET, Tier.LARGE), tasks));
        rows.add(runOne(Config.nonce(BUDGET, Tier.LARGE), tasks));
        rows.add(runOne(Config.routed(BUDGET), tasks));
        return rows;
    }

    public static ContextRow runOne(Config cfg, List<Task> tasks) {
        CaseRunner runner = new CaseRunner();
        PrefixCache cache = PrefixCache.withTtlMinutes(30);
        ModelRouter router = new ModelRouter();

        int success = 0;
        int missing = 0;
        int memoryLost = 0;
        int degraded = 0;
        int lowCap = 0;
        int distracted = 0;
        long inputTokens = 0;
        long rawTokens = 0;
        double cost = 0;
        double saved = 0;
        double cacheHitTokensValue = 0;
        long hits = 0;
        long clock = 0;
        List<Double> latencies = new ArrayList<>();

        for (Task task : tasks) {
            Tier tier = cfg.useRouter() ? router.decide(features(task)).tier() : cfg.fixedTier();
            CaseRunner.Outcome o = runner.run(task, cfg.budgetTokens(), cfg.policy(),
                    cfg.useCache(), cfg.prefixNonce(), cache, clock, tier, cfg.useRouter());
            LlmResult r = o.result();
            clock += (long) r.latencyMs();

            if (r.success()) {
                success++;
            }
            switch (r.failure()) {
                case MISSING_EVIDENCE -> missing++;
                case MEMORY_LOST -> memoryLost++;
                case DEGRADED_EVIDENCE -> degraded++;
                case LOW_CAPABILITY -> lowCap++;
                case DISTRACTED -> distracted++;
                default -> {
                }
            }
            inputTokens += r.inputTokens();
            rawTokens += o.assembly().rawTokens();
            cost += r.cost().total();
            saved += r.cost().savedByCache();
            cacheHitTokensValue += r.cachedTokens();
            if (o.cacheHit()) {
                hits++;
            }
            latencies.add(r.latencyMs());
        }

        double scale = 1000.0 / tasks.size();
        return new ContextRow(cfg.name(), tasks.size(), success,
                round(success / (double) tasks.size()),
                missing, memoryLost, degraded, lowCap, distracted,
                (int) Math.round(inputTokens / (double) tasks.size()),
                (int) Math.round(rawTokens / (double) tasks.size()),
                round(1.0 - inputTokens / (double) rawTokens),
                round(cache.hitRate()),
                round(cost * scale),
                round(saved * scale),
                round(avg(latencies)),
                round(p95(latencies)));
    }

    /** 路由特征从 Task 里抽,单独封一层是为了 bench 只依赖 router 的入参结构,不依赖它怎么打分。 */
    static com.example.ctx.router.RouterFeatures features(Task task) {
        return com.example.ctx.router.RouterFeatures.of(task);
    }

    static double avg(List<Double> xs) {
        return xs.stream().mapToDouble(Double::doubleValue).average().orElse(0);
    }

    static double p95(List<Double> xs) {
        if (xs.isEmpty()) {
            return 0;
        }
        List<Double> sorted = new ArrayList<>(xs);
        sorted.sort(Double::compareTo);
        int idx = (int) Math.ceil(sorted.size() * 0.95) - 1;
        return sorted.get(Math.max(0, Math.min(idx, sorted.size() - 1)));
    }

    static double round(double v) {
        return Math.round(v * 1000) / 1000.0;
    }

    /** 数字自检:任何一行都不该出现"输入 token > 原始 token"或"成本为负"。 */
    public static void assertSane(List<ContextRow> rows) {
        for (ContextRow r : rows) {
            if (r.avgInputTokens() > r.avgRawTokens() + 1) {
                throw new IllegalStateException("装配把 context 撑大了: " + r.config());
            }
            if (r.costPer1k() < 0) {
                throw new IllegalStateException("成本为负: " + r.config());
            }
            if (r.success() > r.tasks()) {
                throw new IllegalStateException("成功数超过任务数: " + r.config());
            }
        }
    }
}
