package com.example.toolrag.bench;

import com.example.toolrag.cache.PrefixCache;
import com.example.toolrag.cache.Seg;
import com.example.toolrag.catalog.ToolCatalog;
import com.example.toolrag.catalog.ToolSpec;
import com.example.toolrag.llm.Session;
import com.example.toolrag.llm.SessionCorpus;
import com.example.toolrag.llm.Turn;
import com.example.toolrag.plan.Plan;
import com.example.toolrag.plan.PlanConfig;
import com.example.toolrag.plan.ToolSetPlanner;
import com.example.toolrag.retrieve.Bm25;
import com.example.toolrag.util.Rng;
import com.example.toolrag.util.Stats;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 工具集装载实验:同一批 240 轮,七种装载策略。
 *
 * <p>模型行为是<b>显式建模</b>的,不是真跑 LLM。三个系数写在 {@link #simulate} 里:
 * 工具数带来的选择噪声、同族工具的动词混淆、缺失工具时"就近糊弄"的概率。
 * 这三个系数决定了绝对数字,但决定不了方向 —— 跑真实模型也会得到同样的
 * 定性结论:工具越多选错越多,集合越抖缓存越废。
 */
public final class ToolBench {

    public static final int SESSIONS = SessionCorpus.SESSIONS;
    public static final long SEED = 20261212L;

    private static final ToolCatalog CATALOG = ToolCatalog.standard();
    private static final Bm25 INDEX = Bm25.of(CATALOG);

    private ToolBench() {
    }

    public static List<Row> runAll() {
        List<Row> rows = new ArrayList<>();
        for (PlanConfig cfg : PlanConfig.matrix()) {
            rows.add(runOne(cfg));
        }
        return rows;
    }

    private record Outcome(boolean success, boolean harmful, boolean absent) {
        static Outcome pass() {
            return new Outcome(true, false, false);
        }

        static Outcome wrongTool() {
            return new Outcome(false, true, false);
        }

        static Outcome missingTool() {
            return new Outcome(false, false, true);
        }
    }

    public static Row runOne(PlanConfig cfg) {
        return runOne(cfg, 0.18);
    }

    public static Row runOne(PlanConfig cfg, double vagueRate) {
        List<Session> sessions = SessionCorpus.generate(SESSIONS, SEED, vagueRate);
        PrefixCache cache = new PrefixCache();
        ToolSetPlanner planner = new ToolSetPlanner(CATALOG, INDEX, cfg);

        int turns = 0;
        int success = 0;
        int harmful = 0;
        int absent = 0;
        int retried = 0;
        int recovered = 0;
        long requestTokens = 0;
        long toolTokens = 0;
        long toolCount = 0;
        double cost = 0;
        List<Long> latencies = new ArrayList<>();

        for (int si = 0; si < sessions.size(); si++) {
            Session session = sessions.get(si);
            planner.resetSession();
            List<Seg> history = new ArrayList<>();

            for (Turn turn : session.turns()) {
                turns++;
                // 每轮独立取样:换一个配置,同一轮抽到的随机数不变,七行才可比。
                double draw = Rng.of(SEED, si, turn.index(), 7);

                Plan plan = planner.next(turn.query());
                Outcome o = simulate(turn, plan.tools(), draw);

                List<Seg> req = request(plan.tools(), history, session.id(), turn);
                PrefixCache.Hit hit = cache.lookup(req);
                cost += Pricing.cost(hit.totalTokens(), hit.cachedTokens(), Pricing.ASSISTANT_TOKENS);
                latencies.add(Pricing.latency(hit.totalTokens(), hit.cachedTokens(), 0));
                requestTokens += hit.totalTokens();
                toolTokens += plan.tokens();
                toolCount += plan.tools().size();
                cache.store(req);

                int retries = 0;
                if (o.absent() && cfg.retryOnMiss()) {
                    retried++;
                    retries++;
                    // 扩容重试:核心 + top40。第二次请求前缀完全不同,缓存基本归零。
                    Plan expanded = planner.expand(turn.query());
                    List<Seg> req2 = request(expanded.tools(), history, session.id(), turn);
                    PrefixCache.Hit h2 = cache.lookup(req2);
                    cost += Pricing.cost(h2.totalTokens(), h2.cachedTokens(), Pricing.ASSISTANT_TOKENS);
                    latencies.add(Pricing.latency(h2.totalTokens(), h2.cachedTokens(), retries));
                    requestTokens += h2.totalTokens();
                    toolTokens += expanded.tokens();
                    toolCount += expanded.tools().size();
                    cache.store(req2);
                    if (expanded.ids().containsAll(turn.required())) {
                        o = Outcome.pass();
                        recovered++;
                    }
                }

                if (o.success()) {
                    success++;
                } else if (o.harmful()) {
                    harmful++;
                } else {
                    absent++;
                }

                history.add(new Seg("u:" + session.id() + ":" + turn.index(), turn.tokens()));
                history.add(new Seg("a:" + session.id() + ":" + turn.index(), Pricing.ASSISTANT_TOKENS));
            }
        }

        return new Row(
                cfg.name(),
                turns,
                success,
                Stats.round(success / (double) turns),
                harmful,
                absent,
                retried,
                recovered,
                Stats.round(toolCount / (double) turns),
                (int) Math.round(toolTokens / (double) turns),
                (int) Math.round(requestTokens / (double) turns),
                Stats.pct(cache.tokenHitRatio()),
                Stats.round(cost * 1000.0 / turns),
                Stats.round(planner.changes() * 1000.0 / turns),
                Stats.avgLong(latencies),
                Stats.p95(latencies));
    }

    /**
     * 行为模型。三个系数就是全部"魔法",你可以自己改:
     * <ul>
     *   <li>工具数量噪声:超过 10 个之后线性上升,30 个以上封顶 10%;</li>
     *   <li>同族混淆:同一个对象的四个动作同时在场,选错动词 +10%;</li>
     *   <li>缺失时就近糊弄:有同族工具在场 62% 会硬调,没有同族 15%。</li>
     * </ul>
     */
    static Outcome simulate(Turn turn, List<ToolSpec> injected, double draw) {
        Set<String> ids = injected.stream().map(ToolSpec::id).collect(Collectors.toSet());
        boolean allPresent = ids.containsAll(turn.required());
        boolean siblingInjected = false;
        for (String rid : turn.required()) {
            ToolSpec r = CATALOG.require(rid);
            if (injected.stream().anyMatch(t -> t.family().equals(r.family()) && !t.id().equals(rid))) {
                siblingInjected = true;
                break;
            }
        }

        if (allPresent) {
            double pCount = clamp((injected.size() - 10) / 200.0, 0, 0.10);
            double pSibling = siblingInjected ? 0.10 : 0;
            double p = 1 - (1 - pCount) * (1 - pSibling);
            return draw < p ? Outcome.wrongTool() : Outcome.pass();
        }
        double pHarm = siblingInjected ? 0.62 : 0.15;
        return draw < pHarm ? Outcome.wrongTool() : Outcome.missingTool();
    }

    private static List<Seg> request(List<ToolSpec> tools, List<Seg> history, String sid, Turn turn) {
        List<Seg> segs = new ArrayList<>(tools.size() + history.size() + 2);
        for (ToolSpec t : tools) {
            segs.add(new Seg("t:" + t.fingerprint(), t.tokens()));
        }
        segs.add(new Seg("sys", Pricing.SYSTEM_TOKENS));
        segs.addAll(history);
        segs.add(new Seg("u:" + sid + ":" + turn.index(), turn.tokens()));
        return segs;
    }

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    /** 表格文本,测试与脚本共用一份,避免"文章里的数字"和"代码跑出来的数字"对不上。 */
    public static String format(List<Row> rows) {
        StringBuilder sb = new StringBuilder();
        sb.append(String.format("%-24s %4s %4s %6s %4s %4s %4s %5s %7s %7s %6s %7s %6s %6s %6s%n",
                "配置", "轮", "成功", "成功率", "误伤", "缺失", "重试", "工具数", "工具tok", "输入tok",
                "命中%", "元/千轮", "变更", "ms", "p95"));
        for (Row r : rows) {
            sb.append(String.format("%-24s %4d %4d %5.1f%% %4d %4d %4d %5.1f %7d %7d %5.1f%% %7.1f %6.0f %6d %6d%n",
                    r.config(), r.turns(), r.success(), r.successRate() * 100, r.harmful(), r.absent(),
                    r.retried(), r.avgTools(), r.avgToolTokens(), r.avgInputTokens(),
                    r.cacheHitPct(), r.costPer1k(), r.churnPer1k(), r.avgMs(), r.p95Ms()));
        }
        return sb.toString();
    }
}
