package com.example.ctx.bench;

import com.example.ctx.cache.PrefixCache;
import com.example.ctx.ctx.Assembler;
import com.example.ctx.ctx.Budget;
import com.example.ctx.ctx.ContextItem;
import com.example.ctx.ctx.Kind;
import com.example.ctx.ctx.Policy;
import com.example.ctx.model.Cost;
import com.example.ctx.model.Tier;

import java.util.ArrayList;
import java.util.List;

/**
 * 单会话成本曲线:12 轮对话,每一轮都把完整上下文重发一遍。
 *
 * <p>这个实验只用一句话就能解释为什么 Agent 的账单长得不像线性:
 * <b>每一轮都在为前面所有轮付费。</b>
 *
 * <p>第 N 轮的输入 token ≈ 固定头(系统 + 工具 + 记忆)+ N × 每轮增量,
 * 累计成本 ≈ Σ(N) ≈ N²。十二轮对话,第十二轮的单价是第一轮的 6 倍,
 * 累计成本是第一轮的 78 倍 —— 这就是"聊得越久越贵"的数学来源,
 * 也是"上下文预算是省钱手段"这个说法里最容易被忽略的那一半:
 * 它不只是把单次成本压下来,而是<b>把 N² 压回 N</b>。
 */
public final class CostCurve {

    public static final int TURNS = 12;
    public static final int BUDGET = 4_200;
    private static final Tier TIER = Tier.LARGE;
    private static final int BASE_RETRIEVAL = 4;
    private static final int NEW_RETRIEVAL_PER_TURN = 3;
    private static final int TURN_TOKENS = 400;

    private CostCurve() {
    }

    public static List<CurveRow> run() {
        PrefixCache cache = PrefixCache.longLived();
        Assembler budgeted = new Assembler(Budget.of(BUDGET), Policy.STABLE_PREFIX);
        Assembler raw = new Assembler(Budget.of(Integer.MAX_VALUE), Policy.FULL);

        List<CurveRow> rows = new ArrayList<>();
        double cumRaw = 0;
        double cumBudget = 0;
        long clock = 0;

        for (int turn = 1; turn <= TURNS; turn++) {
            List<ContextItem> items = build(turn);

            var rawAsm = raw.assemble(items);
            var budAsm = budgeted.assemble(items);
            boolean hit = cache.lookup(budAsm.prefixHash(), clock);

            int outputTokens = 320;
            double rawCost = Cost.of(TIER, rawAsm.tokens(), 0, outputTokens).total();
            double budCost = Cost.of(TIER, budAsm.tokens(),
                    hit ? Math.min(budAsm.prefixTokens(), budAsm.tokens()) : 0, outputTokens).total();

            cumRaw += rawCost;
            cumBudget += budCost;
            clock += (long) (TIER.baseLatencyMs() + budAsm.tokens() * 0.04);

            rows.add(new CurveRow(turn, rawAsm.tokens(), budAsm.tokens(),
                    round(rawCost), round(budCost), round(cumRaw), round(cumBudget),
                    hit, budAsm.dropped().size()));
        }
        return rows;
    }

    private static List<ContextItem> build(int turn) {
        List<ContextItem> items = new ArrayList<>();
        items.add(new ContextItem("sys", Kind.SYSTEM, "订单域运维助手的系统提示词", 700, 0));
        for (int t = 1; t <= 6; t++) {
            items.add(new ContextItem(String.format("tool:%02d", t), Kind.TOOL_SCHEMA,
                    "工具 " + t + " 的 Schema", 100, 0));
        }
        items.add(new ContextItem("mem", Kind.MEMORY, "记忆摘要", 300, 0));
        for (int r = 0; r < BASE_RETRIEVAL; r++) {
            items.add(new ContextItem("KB-" + (2000 + r), Kind.RETRIEVAL,
                    "初始检索片段", 190, r));
        }
        for (int t = 1; t <= turn; t++) {
            items.add(new ContextItem("turn:" + t, Kind.TURN,
                    "第 " + t + " 轮的用户提问与助手回答", TURN_TOKENS, turn - t));
            for (int r = 0; r < NEW_RETRIEVAL_PER_TURN; r++) {
                items.add(new ContextItem("KB-" + (3000 + (t - 1) * NEW_RETRIEVAL_PER_TURN + r),
                        Kind.RETRIEVAL, "第 " + t + " 轮召回片段", 190, turn - t));
            }
        }
        items.add(new ContextItem("q", Kind.QUESTION, "当前问题", 60, 0));
        return items;
    }

    static double round(double v) {
        return Math.round(v * 10000) / 10000.0;
    }
}
