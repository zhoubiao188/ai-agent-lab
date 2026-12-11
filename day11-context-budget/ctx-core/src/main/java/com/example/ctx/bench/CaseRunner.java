package com.example.ctx.bench;

import com.example.ctx.cache.PrefixCache;
import com.example.ctx.ctx.Assembler;
import com.example.ctx.ctx.Budget;
import com.example.ctx.ctx.Policy;
import com.example.ctx.llm.MockModel;
import com.example.ctx.llm.Task;
import com.example.ctx.model.Tier;

/**
 * 一次"装配 + 调用"的完整走法,两个评测共用。
 *
 * <p>注意顺序:先装配、再查缓存、最后调用。缓存查询必须发生在装配<b>之后</b>,
 * 因为要缓存的正是"装配出来的那段前缀" —— 顺序反了就只能按请求体哈希去猜,命中率会很假。
 */
final class CaseRunner {

    private final MockModel model = new MockModel();

    record Outcome(com.example.ctx.llm.LlmResult result,
                   com.example.ctx.ctx.Assembly assembly,
                   boolean cacheHit) {
    }

    Outcome run(Task task, int budgetTokens, Policy policy, boolean cacheEnabled,
                boolean prefixNonce, PrefixCache cache, long clock, Tier tier) {
        return run(task, budgetTokens, policy, cacheEnabled, prefixNonce, cache, clock, tier, false);
    }

    /**
     * @param escalateOnDegraded 装配器用了摘要(证据降级)时,主动把档位升一级。
     *                           <b>这条联动是整个工程里最容易漏的一环</b>:压缩和路由分属两个团队时,
     *                           压缩省下的那点 token 会被"降级导致的答错"成倍还回去。
     */
    Outcome run(Task task, int budgetTokens, Policy policy, boolean cacheEnabled,
                boolean prefixNonce, PrefixCache cache, long clock, Tier tier,
                boolean escalateOnDegraded) {
        return run(task, budgetTokens, policy, cacheEnabled, prefixNonce, cache, clock, tier,
                escalateOnDegraded, 0.80);
    }

    /**
     * @param budgetFactor 预算占该档位有效注意力窗口的比例。0.80 是"能塞但容易漏",
     *                     0.60 是"留出 40% 余量"—— 这个系数比任何提示词技巧都影响准确率。
     */
    Outcome run(Task task, int budgetTokens, Policy policy, boolean cacheEnabled,
                boolean prefixNonce, PrefixCache cache, long clock, Tier tier,
                boolean escalateOnDegraded, double budgetFactor) {
        Task effective = prefixNonce ? task.withPrefixNonce(task.id()) : task;
        // 预算必须跟着档位走:同一个预算,对大模型只是"三分之一",对小模型就是"塞满"。
        // 用 attentionWindow 的 80% 作为硬上限,是把"塞得进去"和"答得出来"分开的那一步。
        int effectiveBudget = Math.min(budgetTokens, (int) (tier.attentionWindow() * budgetFactor));
        Assembler assembler = new Assembler(Budget.of(effectiveBudget), policy);
        var asm = assembler.assemble(effective.items());
        Tier chosen = tier;
        if (escalateOnDegraded && asm.summary() != null && tier != Tier.LARGE) {
            chosen = tier.up();
        }
        boolean hit = cacheEnabled && cache.lookup(asm.prefixHash(), clock);
        var result = model.complete(effective, asm, chosen, hit);
        return new Outcome(result, asm, hit);
    }

    MockModel model() {
        return model;
    }
}
