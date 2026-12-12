package com.example.toolrag;

import com.example.toolrag.bench.ChurnBench;
import com.example.toolrag.bench.ChurnRow;
import com.example.toolrag.bench.KRow;
import com.example.toolrag.bench.KSweep;
import com.example.toolrag.bench.Row;
import com.example.toolrag.bench.ToolBench;
import com.example.toolrag.bench.VagueRow;
import com.example.toolrag.bench.VagueSweep;
import com.example.toolrag.cache.PrefixCache;
import com.example.toolrag.cache.Seg;
import com.example.toolrag.catalog.ToolCatalog;
import com.example.toolrag.catalog.ToolSpec;
import com.example.toolrag.plan.Plan;
import com.example.toolrag.plan.PlanConfig;
import com.example.toolrag.plan.ToolSetPlanner;
import com.example.toolrag.retrieve.Bm25;
import com.example.toolrag.retrieve.Scored;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 这些不是功能测试,是<b>结论测试</b>:锁住文章里那几个方向性判断。
 * 数字可以漂,方向不能反 —— 方向反了说明模型逻辑改了,文章跟着作废。
 */
class ToolRagTest {

    private static final ToolCatalog CATALOG = ToolCatalog.standard();
    private static final Bm25 INDEX = Bm25.of(CATALOG);

    @Test
    @DisplayName("目录:240 个、id 唯一、核心集 12 个、全量约 2.9 万 token")
    void catalogShape() {
        assertEquals(240, CATALOG.size());
        assertEquals(240, CATALOG.tools().stream().map(ToolSpec::id).distinct().count());
        assertEquals(12, CATALOG.core().size());
        assertTrue(CATALOG.totalTokens() > 25_000, "全量工具块应上万 token,实际 " + CATALOG.totalTokens());
        assertTrue(CATALOG.totalTokens() < 40_000);
        for (ToolSpec t : CATALOG.tools()) {
            assertTrue(t.tokens() > 60 && t.tokens() < 400, t.id() + " token 不合理 " + t.tokens());
        }
    }

    @Test
    @DisplayName("切词:中文按单字 + 二字,英文按整词")
    void tokenizer() {
        List<String> toks = Bm25.tokenize("查一下退款单 status_2");
        assertTrue(toks.contains("退"), "应含单字: " + toks);
        assertTrue(toks.contains("退款"), "应含二字: " + toks);
        assertTrue(toks.contains("status"), "英文应整词保留: " + toks);
    }

    @Test
    @DisplayName("检索:口语 query 能把对应工具顶进 top3,模糊 query 拿零分")
    void retrievalFindsTool() {
        List<Scored> top = INDEX.rank("查一下退款单现在什么状态", 3);
        assertTrue(top.stream().anyMatch(s -> s.tool().id().equals("refund.bill.query")),
                "top3 应含 refund.bill.query,实际 " + top.stream().map(s -> s.tool().id()).toList());
        double specific = top.get(0).score();
        List<Scored> vague = INDEX.rank("嗯,接着来", 3);
        assertTrue(vague.get(0).score() < specific * 0.4,
                "模糊 query 的检索信号应只有明确指令的四成以下:" + vague.get(0).score() + " vs " + specific);
    }

    @Test
    @DisplayName("规划器:同一 query 重复规划不算变更")
    void stablePlannerDoesNotChurn() {
        ToolSetPlanner planner = new ToolSetPlanner(CATALOG, INDEX,
                new PlanConfig("T2", PlanConfig.Mode.RAG_STABLE, 8));
        Plan first = planner.next("查一下退款单现在什么状态");
        Plan second = planner.next("查一下退款单现在什么状态");
        assertTrue(first.changed(), "第一次必然算变更");
        assertFalse(second.changed(), "同一 query 第二遍不该变");
        assertEquals(first.ids(), second.ids());
        assertEquals(0, planner.changes(), "会话首轮不算变更,第二遍又没变,所以是 0");
    }

    @Test
    @DisplayName("排序:按分数排 vs 按 id 排,集合一样、顺序不同")
    void scoreOrderDiffersFromIdOrder() {
        String q = "把这个退款单撤了吧";
        List<String> byScore = new ToolSetPlanner(CATALOG, INDEX,
                new PlanConfig("T1", PlanConfig.Mode.RAG_SCORE, 8)).next(q).ids();
        List<String> byId = new ToolSetPlanner(CATALOG, INDEX,
                new PlanConfig("T2", PlanConfig.Mode.RAG_STABLE, 8)).next(q).ids();
        assertEquals(byScore.size(), byId.size());
        assertEquals(byScore.stream().sorted().toList(), byId, "按 id 排的就是排序后的同一集合");
        assertNotEquals(byScore, byId, "分数序不该恰好等于 id 序");
    }

    @Test
    @DisplayName("缓存:第一位工具变了,后面全部作废(工具块在位置 0)")
    void cacheDiesWhenFirstToolChanges() {
        PrefixCache cache = new PrefixCache();
        List<Seg> base = segs("a", "b", "c");
        cache.lookup(base);
        cache.store(base);

        List<Seg> same = segs("a", "b", "c");
        assertEquals(total(same), cache.lookup(same).cachedTokens(), "完全一致应全命中");

        List<Seg> firstChanged = segs("x", "b", "c");
        assertEquals(0, cache.lookup(firstChanged).cachedTokens(), "首位变了就该 0 命中");

        // 系统提示词排在工具块之后:工具块里最后一个工具变了,系统提示词也一起作废。
        List<Seg> lastChanged = segs("a", "b", "z");
        assertEquals(200, cache.lookup(lastChanged).cachedTokens(),
                "只有最后一个工具变,前两个工具仍命中,但系统提示词已经不在前缀里了");
    }

    @Test
    @DisplayName("主表:七行都合法,且'只改顺序'能在准确率不变的前提下变便宜")
    void matrixSane() {
        List<Row> rows = ToolBench.runAll();
        assertEquals(7, rows.size());
        Row t0 = rows.get(0);
        Row t1 = rows.get(1);
        Row t2 = rows.get(2);
        assertTrue(t0.avgToolTokens() > 25_000, "全量注入应 > 25k,实际 " + t0.avgToolTokens());
        for (Row r : rows) {
            assertEquals(240, r.turns(), r.config());
            assertTrue(r.successRate() > 0.5 && r.successRate() <= 1.0, r.config() + " " + r.successRate());
            assertTrue(r.costPer1k() > 0, r.config());
            assertEquals(r.turns(), r.success() + r.harmful() + r.absent(), r.config() + " 三类结果没对齐");
            assertTrue(r.cacheHitPct() >= 0 && r.cacheHitPct() <= 100, r.config());
        }
        assertEquals(t1.successRate(), t2.successRate(), "同一集合只改顺序,准确率必须完全一样");
        assertTrue(t2.cacheHitPct() > t1.cacheHitPct(), "顺序稳定应提升命中率");
        assertTrue(t2.costPer1k() < t1.costPer1k(), "顺序稳定应更便宜:" + t2.costPer1k() + " vs " + t1.costPer1k());
        assertTrue(t0.costPer1k() > t2.costPer1k() * 1.5, "全量注入应明显更贵");
    }

    @Test
    @DisplayName("重试:能救回几轮,但每救一轮要付数倍的钱,且救不回误伤")
    void retryIsExpensive() {
        List<Row> rows = ToolBench.runAll();
        Row t2 = rows.get(2);
        Row t3 = rows.get(3);
        assertTrue(t3.retried() > 0, "应该触发过重试");
        assertTrue(t3.recovered() >= 1, "重试应该救回一些");
        assertTrue(t3.absent() < t2.absent(), "缺失应减少");
        assertEquals(t2.harmful(), t3.harmful(), "误伤发生在重试之前,救不回来");
        double perRecovered = (t3.costPer1k() - t2.costPer1k()) / t3.recovered();
        assertTrue(perRecovered > 2.0, "每救一轮的边际成本应远高于一轮均价,实际 " + perRecovered);
    }

    @Test
    @DisplayName("粘性:缺失大幅下降、成本下降,但误伤上升 —— 省钱是从准确率里抠出来的")
    void stickyTradesAccuracyForCache() {
        List<Row> rows = ToolBench.runAll();
        Row t5 = rows.get(5);
        Row t6 = rows.get(6);
        assertTrue(t6.churnPer1k() < t5.churnPer1k(), "粘性应减少变更");
        assertTrue(t6.cacheHitPct() > t5.cacheHitPct(), "粘性应提升命中率");
        assertTrue(t6.absent() < t5.absent(), "粘性应减少'手里没工具'");
        assertTrue(t6.harmful() > t5.harmful(), "粘性会让旧工具集里的同族兄弟顶上来");
        assertTrue(t6.costPer1k() < t5.costPer1k(), "粘性应更便宜");
    }

    @Test
    @DisplayName("K 扫描:召回单调不降,K 越大准确率反而越低")
    void kSweepTradeoff() {
        List<KRow> rows = KSweep.run();
        assertEquals(7, rows.size());
        for (int i = 1; i < rows.size(); i++) {
            assertTrue(rows.get(i).recall() >= rows.get(i - 1).recall() - 1e-9,
                    "K 越大召回不该下降");
        }
        assertTrue(rows.get(0).recall() < 0.95, "K=4 召回不该接近满分,实际 " + rows.get(0).recall());
        assertEquals(rows.get(2).recall(), rows.get(6).recall(), 0.02,
                "召回在 K=8 就到顶了,加到 32 也不涨:" + rows.get(2).recall() + " vs " + rows.get(6).recall());
        assertTrue(rows.get(6).successRate() < rows.get(2).successRate(), "K=32 的准确率应低于 K=8");
        assertTrue(rows.get(6).costPer1k() > rows.get(2).costPer1k() * 1.5, "K=32 应明显更贵");
    }

    @Test
    @DisplayName("变更率:越抖越贵,全抖等于没有缓存")
    void churnCostsMoney() {
        List<ChurnRow> rows = ChurnBench.run();
        assertEquals(5, rows.size());
        assertEquals(100.0, rows.get(0).cacheHitPct(), 2.0, "不换工具时应接近全命中");
        assertTrue(rows.get(4).cacheHitPct() < 40, "每轮都换只能命中工具块的前 7 个,实测 " + rows.get(4).cacheHitPct());
        assertTrue(rows.get(4).cacheHitPct() < rows.get(0).cacheHitPct() * 0.45, "命中率应腰斩以上");
        for (int i = 1; i < rows.size(); i++) {
            assertTrue(rows.get(i).cacheHitPct() <= rows.get(i - 1).cacheHitPct() + 1e-9, "命中率应随变更率下降");
            assertTrue(rows.get(i).costPer1k() >= rows.get(i - 1).costPer1k() - 1e-9, "成本应随变更率上升");
        }
        assertTrue(rows.get(4).costPer1k() > rows.get(0).costPer1k() * 3, "全抖的成本应数倍于不抖");
    }

    @Test
    @DisplayName("核心集的回本点:模糊追问少时是纯负担,多时才救命")
    void coreSetBreakeven() {
        List<VagueRow> rows = VagueSweep.run();
        assertEquals(4, rows.size());
        VagueRow low = rows.get(0);
        VagueRow high = rows.get(2);
        assertTrue(low.coreSuccess() < low.ragSuccess(), "5% 模糊追问时核心集应拖后腿");
        assertTrue(high.coreSuccess() > high.ragSuccess(), "35% 模糊追问时核心集应翻盘");
        assertTrue(high.ragAbsent() > high.coreAbsent() * 2, "差额应该体现在'手里没工具'上");
    }

    private static List<Seg> segs(String t1, String t2, String t3) {
        List<Seg> list = new ArrayList<>();
        list.add(new Seg("t:" + t1 + "#100", 100));
        list.add(new Seg("t:" + t2 + "#100", 100));
        list.add(new Seg("t:" + t3 + "#100", 100));
        list.add(new Seg("sys", 1400));
        return list;
    }

    private static long total(List<Seg> segs) {
        long sum = 0;
        for (Seg s : segs) {
            sum += s.tokens();
        }
        return sum;
    }
}
