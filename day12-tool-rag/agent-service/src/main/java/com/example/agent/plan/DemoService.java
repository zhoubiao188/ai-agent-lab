package com.example.agent.plan;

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

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.springframework.stereotype.Service;

/**
 * 演示服务:把一个 4 轮会话完整回放一遍,每一步都给出"装了多少工具 / 命中多少缓存"。
 *
 * <p>它是文章的"可交互版":你想看"把顺序从分数改成 id"到底省在哪一段,
 * 就把同一个会话跑两遍,对比每一步的 cached 列。
 */
@Service
public class DemoService {

    private final ToolCatalog catalog = ToolCatalog.standard();
    private final Bm25 index = Bm25.of(catalog);

    public record Step(
            int turn,
            String query,
            boolean vague,
            List<String> tools,
            List<String> required,
            boolean requiredCovered,
            int toolTokens,
            int inputTokens,
            int cachedTokens,
            double cachePct,
            boolean changed,
            double costYuan,
            long ms) {
    }

    public record Trace(
            String sessionId,
            String topic,
            String config,
            List<Step> steps,
            double totalCostYuan,
            double cachePct,
            int changes) {
    }

    public record ToolView(String id, String name, String domain, String verb, int tokens, String desc) {
    }

    public Trace replay(String mode, int k, int sessionIndex) {
        List<Session> sessions = SessionCorpus.generate(SessionCorpus.SESSIONS, 20261212L);
        Session session = sessions.get(Math.floorMod(sessionIndex, sessions.size()));
        PlanConfig cfg = config(mode, k);
        ToolSetPlanner planner = new ToolSetPlanner(catalog, index, cfg);
        PrefixCache cache = new PrefixCache();

        List<Seg> history = new ArrayList<>();
        List<Step> steps = new ArrayList<>();
        double total = 0;
        long cachedSum = 0;
        long totalSum = 0;

        for (Turn turn : session.turns()) {
            Plan plan = planner.next(turn.query());
            List<Seg> req = new ArrayList<>(plan.tools().size() + history.size() + 2);
            for (ToolSpec t : plan.tools()) {
                req.add(new Seg("t:" + t.fingerprint(), t.tokens()));
            }
            req.add(new Seg("sys", 1400));
            req.addAll(history);
            req.add(new Seg("u:" + session.id() + ":" + turn.index(), turn.tokens()));

            PrefixCache.Hit hit = cache.lookup(req);
            double cost = com.example.toolrag.bench.Pricing.cost(hit.totalTokens(), hit.cachedTokens(), 220);
            long ms = com.example.toolrag.bench.Pricing.latency(hit.totalTokens(), hit.cachedTokens(), 0);
            total += cost;
            cachedSum += hit.cachedTokens();
            totalSum += hit.totalTokens();

            Set<String> ids = new HashSet<>(plan.ids());
            steps.add(new Step(turn.index() + 1, turn.query(), turn.vague(), plan.ids(), turn.required(),
                    ids.containsAll(turn.required()), plan.tokens(), (int) hit.totalTokens(),
                    (int) hit.cachedTokens(),
                    Math.round(hit.totalTokens() == 0 ? 0 : hit.cachedTokens() * 1000.0 / hit.totalTokens()) / 10.0,
                    plan.changed(), Math.round(cost * 1_000_000) / 1_000_000.0, ms));

            cache.store(req);
            history.add(new Seg("u:" + session.id() + ":" + turn.index(), turn.tokens()));
            history.add(new Seg("a:" + session.id() + ":" + turn.index(), 220));
        }

        double pct = totalSum == 0 ? 0 : Math.round(cachedSum * 1000.0 / totalSum) / 10.0;
        return new Trace(session.id(), session.topic(), cfg.name(), steps,
                Math.round(total * 1_000_000) / 1_000_000.0, pct, planner.changes());
    }

    public List<ToolView> catalog(boolean coreOnly, String domain) {
        List<ToolSpec> list = coreOnly ? catalog.core() : catalog.tools();
        return list.stream()
                .filter(t -> domain == null || domain.isBlank() || t.domainKey().equals(domain))
                .map(t -> new ToolView(t.id(), t.name(), t.domainLabel(), t.verb(), t.tokens(), t.desc()))
                .toList();
    }

    public String summary() {
        return "工具 %d 个 / 全量 %d token / 平均 %d token 一个 / 核心集 %d 个".formatted(
                catalog.size(), catalog.totalTokens(), catalog.totalTokens() / catalog.size(),
                catalog.core().size());
    }

    private PlanConfig config(String mode, int k) {
        PlanConfig.Mode m;
        try {
            m = PlanConfig.Mode.valueOf(mode == null ? "RAG_STABLE" : mode.toUpperCase());
        } catch (IllegalArgumentException e) {
            m = PlanConfig.Mode.RAG_STABLE;
        }
        int kk = m == PlanConfig.Mode.FULL ? 0 : Math.max(1, Math.min(32, k));
        return new PlanConfig(m.name(), m, kk);
    }
}
