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
 * 路由实验:同一批任务,五种"用哪个模型"的决策方式。
 *
 * <p>上下文装配固定为 C4(稳定前缀 + 缓存),只在档位上做变量 ——
 * 否则你分不清成本变化是"装配省下来的"还是"换小模型省下来的"。
 *
 * <p>「路由 + 升级重试」是唯一一个诚实的路由方案:它承认自己会判错,
 * 并把判错的代价(重跑一次的钱)算进总账。前四行是它的对照组。
 */
public final class RouterBench {

    public static final int TASKS = 400;
    public static final long SEED = 20261211L;
    private static final int BUDGET = 4_200;

    private RouterBench() {
    }

    public static List<RouterRow> runAll() {
        List<Task> tasks = TaskCorpus.generate(TASKS, SEED);
        double largeCost = runFixed("全部用大模型", tasks, Tier.LARGE).avgCostPer1k();

        List<RouterRow> rows = new ArrayList<>();
        rows.add(withRatio(runFixed("全部用小模型", tasks, Tier.SMALL), largeCost));
        rows.add(withRatio(runFixed("全部用中模型", tasks, Tier.MEDIUM), largeCost));
        rows.add(withRatio(runFixed("全部用大模型", tasks, Tier.LARGE), largeCost));
        rows.add(withRatio(runRouted("路由(不重试)", tasks, false), largeCost));
        rows.add(withRatio(runRouted("路由 + 升级重试", tasks, true), largeCost));
        rows.add(withRatio(runRouted("路由 + 升级 + 预算收紧到 60%", tasks, true, 0.60), largeCost));
        return rows;
    }

    private static RouterRow withRatio(RouterRow row, double largeCost) {
        double ratio = largeCost == 0 ? 0 : row.avgCostPer1k() / largeCost * 100;
        return new RouterRow(row.strategy(), row.tasks(), row.success(), row.successRate(),
                row.misrouteUnder(), row.misrouteOver(), row.escalated(), row.escalateSuccess(),
                row.capFail(), row.distractFail(), row.evidenceLost(),
                row.avgCostPer1k(), Math.round(ratio * 10) / 10.0, row.avgMs(), row.p95Ms());
    }

    private static RouterRow runFixed(String name, List<Task> tasks, Tier tier) {
        CaseRunner runner = new CaseRunner();
        PrefixCache cache = PrefixCache.withTtlMinutes(30);
        long clock = 0;
        int success = 0;
        int under = 0;
        int capFail = 0;
        int distractFail = 0;
        int evidenceLost = 0;
        double cost = 0;
        List<Double> latencies = new ArrayList<>();
        for (Task task : tasks) {
            if (tier.capability() < task.difficulty()) {
                under++;
            }
            var o = runner.run(task, BUDGET, com.example.ctx.ctx.Policy.STABLE_PREFIX,
                    true, false, cache, clock, tier);
            clock += (long) o.result().latencyMs();
            if (o.result().success()) {
                success++;
            }
            switch (o.result().failure()) {
                case LOW_CAPABILITY, DEGRADED_EVIDENCE -> capFail++;
                case DISTRACTED -> distractFail++;
                case MISSING_EVIDENCE, MEMORY_LOST -> evidenceLost++;
                default -> {
                }
            }
            cost += o.result().cost().total();
            latencies.add(o.result().latencyMs());
        }
        double scale = 1000.0 / tasks.size();
        return new RouterRow(name, tasks.size(), success, round(success / (double) tasks.size()),
                under, 0, 0, 0, capFail, distractFail, evidenceLost,
                round(cost * scale), 100, round(ContextBench.avg(latencies)),
                round(ContextBench.p95(latencies)));
    }

    private static RouterRow runRouted(String name, List<Task> tasks, boolean escalate) {
        return runRouted(name, tasks, escalate, 0.80);
    }

    private static RouterRow runRouted(String name, List<Task> tasks, boolean escalate,
                                      double budgetFactor) {
        CaseRunner runner = new CaseRunner();
        ModelRouter router = new ModelRouter();
        PrefixCache cache = PrefixCache.withTtlMinutes(30);
        long clock = 0;
        int success = 0;
        int under = 0;
        int over = 0;
        int escalated = 0;
        int escalateSuccess = 0;
        int capFail = 0;
        int distractFail = 0;
        int evidenceLost = 0;
        double cost = 0;
        List<Double> latencies = new ArrayList<>();

        for (Task task : tasks) {
            Tier decided = router.decide(ContextBench.features(task)).tier();
            if (decided.capability() < task.difficulty()) {
                under++;
            } else if (decided.capability() > task.difficulty()) {
                over++;
            }
            var first = runner.run(task, BUDGET, com.example.ctx.ctx.Policy.STABLE_PREFIX,
                    true, false, cache, clock, decided, false, budgetFactor);
            clock += (long) first.result().latencyMs();
            cost += first.result().cost().total();
            double totalLatency = first.result().latencyMs();

            boolean ok = first.result().success();
            if (!ok && escalate && first.result().retryableByEscalation()
                    && decided != Tier.LARGE) {
                escalated++;
                Tier up = decided.up();
                var second = runner.run(task, BUDGET, com.example.ctx.ctx.Policy.STABLE_PREFIX,
                        true, false, cache, clock, up, false, budgetFactor);
                clock += (long) second.result().latencyMs();
                cost += second.result().cost().total();
                totalLatency += second.result().latencyMs();
                if (second.result().success()) {
                    ok = true;
                    escalateSuccess++;
                }
            }
            if (ok) {
                success++;
            } else {
                switch (first.result().failure()) {
                    case LOW_CAPABILITY, DEGRADED_EVIDENCE -> capFail++;
                    case DISTRACTED -> distractFail++;
                    case MISSING_EVIDENCE, MEMORY_LOST -> evidenceLost++;
                    default -> {
                    }
                }
            }
            latencies.add(totalLatency);
        }
        double scale = 1000.0 / tasks.size();
        return new RouterRow(name, tasks.size(), success, round(success / (double) tasks.size()),
                under, over, escalated, escalateSuccess, capFail, distractFail, evidenceLost,
                round(cost * scale), 100,
                round(ContextBench.avg(latencies)), round(ContextBench.p95(latencies)));
    }

    static double round(double v) {
        return Math.round(v * 1000) / 1000.0;
    }

    /** 自检:升级重试不该让成功率下降。 */
    public static void assertEscalationHelps(List<RouterRow> rows) {
        RouterRow plain = rows.get(3);
        RouterRow esc = rows.get(4);
        if (esc.success() < plain.success()) {
            throw new IllegalStateException("升级重试把成功率弄低了,结论方向错了");
        }
    }
}
