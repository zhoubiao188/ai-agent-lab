package com.example.agent.api;

import com.example.ctx.cache.PrefixCache;
import com.example.ctx.ctx.Assembly;
import com.example.ctx.ctx.Assembler;
import com.example.ctx.ctx.Budget;
import com.example.ctx.ctx.ContextItem;
import com.example.ctx.ctx.Policy;
import com.example.ctx.llm.MockModel;
import com.example.ctx.llm.Task;
import com.example.ctx.llm.TaskCorpus;
import com.example.ctx.model.Cost;
import com.example.ctx.model.Tier;
import com.example.ctx.router.ModelRouter;
import com.example.ctx.router.RouterFeatures;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 演示用的服务层。
 *
 * <p>它保存着<b>一个有状态的缓存</b>,所以同一个页面连点两次"装配"能看到命中率从 0 到 100%,
 * 打开"前缀带追踪号"再点一次又会看到它掉回 0 —— 这是文章第三节那个事故的可交互版本。
 */
@Service
public class DemoService {

    private final Task task;
    private final PrefixCache cache = PrefixCache.withTtlMinutes(30);
    private final MockModel model = new MockModel();
    private final ModelRouter router = new ModelRouter();
    private long clock;
    private boolean lastWasNonce;

    public DemoService() {
        // 固定 seed,保证每次启动看到的是同一份上下文 —— 演示要可复现。
        List<Task> tasks = TaskCorpus.generate(1, 20261211L);
        this.task = tasks.get(0);
    }

    public Map<String, Object> session() {
        int raw = task.items().stream().mapToInt(ContextItem::tokens).sum();
        List<Map<String, Object>> items = new ArrayList<>();
        for (ContextItem it : task.items()) {
            items.add(Map.of("id", it.id(), "kind", it.kind().name(), "tokens", it.tokens(),
                    "stable", it.kind().stable(), "text", it.text()));
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("taskId", task.id());
        out.put("question", task.question());
        out.put("rawTokens", raw);
        out.put("difficulty", task.difficulty());
        out.put("requiredEvidence", task.requiredEvidence());
        out.put("needsMemory", task.needsMemory());
        out.put("items", items);
        out.put("tiers", tiers());
        return out;
    }

    public List<Map<String, Object>> tiers() {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Tier t : Tier.values()) {
            out.add(Map.of("code", t.code(), "capability", t.capability(),
                    "inputPrice", t.inputPricePerMillion(), "outputPrice", t.outputPricePerMillion(),
                    "baseLatencyMs", t.baseLatencyMs(), "attentionWindow", t.attentionWindow()));
        }
        return out;
    }

    /** 按给定配置装配一次,并把"为什么这么装"摊开给前端。 */
    public Map<String, Object> assemble(int budgetTokens, Policy policy, boolean useCache,
                                        boolean prefixNonce, Tier tier, boolean autoRoute) {
        Task effective = prefixNonce ? task.withPrefixNonce("REQ-" + (clock % 997)) : task;
        int effectiveBudget = Math.min(budgetTokens, (int) (tier.attentionWindow() * 0.80));
        Assembly asm = new Assembler(Budget.of(effectiveBudget), policy).assemble(effective.items());

        RouterFeatures features = RouterFeatures.of(task);
        var decision = router.decide(features);
        Tier chosen = autoRoute ? decision.tier() : tier;
        if (!autoRoute && asm.summary() != null && tier != Tier.LARGE) {
            chosen = tier.up();
        }

        long now = clock += 1_200;
        boolean hit = useCache && cache.lookup(asm.prefixHash(), now);
        long cachedTokens = hit ? Math.min(asm.prefixTokens(), asm.tokens()) : 0;
        Cost cost = Cost.of(chosen, asm.tokens(), cachedTokens, task.outputTokens());

        // 不设预算时花多少钱 —— 前端用它画"省了多少"
        Assembly full = new Assembler(Budget.of(Integer.MAX_VALUE), Policy.FULL).assemble(effective.items());
        Cost fullCost = Cost.of(chosen, full.tokens(), 0, task.outputTokens());

        Map<String, Object> out = new LinkedHashMap<>(Assembler.describe(asm));
        out.put("budget", effectiveBudget);
        out.put("policy", policy.name());
        out.put("tier", chosen.code());
        out.put("routedFrom", decision.tier().code());
        out.put("routeScore", decision.score());
        out.put("routeReason", decision.reason());
        out.put("cacheHit", hit);
        out.put("cacheHitRate", Math.round(cache.hitRate() * 1000) / 1000.0);
        out.put("cacheHits", cache.hits());
        out.put("cacheMisses", cache.misses());
        out.put("prefixHash", asm.prefixHash());
        out.put("tokensByKind", asm.tokensByKind());
        out.put("costYuan", round(cost.total()));
        out.put("costPer1k", round(cost.total() * 1_000));
        out.put("fullCostPer1k", round(fullCost.total() * 1_000));
        out.put("cachedYuan", round(cost.cachedYuan()));
        out.put("latencyMs", estimateLatency(chosen, asm.tokens(), task.outputTokens(), hit));
        out.put("fullLatencyMs", estimateLatency(chosen, full.tokens(), task.outputTokens(), false));
        out.put("evidence", evidenceStatus(asm));
        out.put("needsMemory", task.needsMemory());
        out.put("memoryKept", asm.presenceOf("mem") == Assembly.Presence.FULL);
        lastWasNonce = prefixNonce;
        return out;
    }

    private Map<String, String> evidenceStatus(Assembly asm) {
        Map<String, String> out = new LinkedHashMap<>();
        for (String id : task.requiredEvidence()) {
            out.put(id, asm.presenceOf(id).name());
        }
        return out;
    }

    private double estimateLatency(Tier tier, int inputTokens, int outputTokens, boolean hit) {
        double prefill = hit ? inputTokens * 0.018 : inputTokens * 0.045;
        return Math.round((tier.baseLatencyMs() * (hit ? 0.62 : 1.0) + prefill + outputTokens * 0.06));
    }

    public boolean lastWasNonce() {
        return lastWasNonce;
    }

    public void resetCache() {
        cache.reset();
    }

    private static double round(double v) {
        return Math.round(v * 100000) / 100000.0;
    }
}
