package com.example.ctx;

import com.example.ctx.cache.PrefixCache;
import com.example.ctx.llm.Task;
import com.example.ctx.llm.TaskCorpus;
import com.example.ctx.model.Tier;
import com.example.ctx.router.ModelRouter;
import com.example.ctx.router.RouterFeatures;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CacheAndRouterTest {

    @Test
    @DisplayName("首次未命中,第二次命中;TTL 过后再失效")
    void cacheLifecycle() {
        PrefixCache cache = PrefixCache.withTtlMinutes(30);
        assertFalse(cache.lookup("abc", 0));
        assertTrue(cache.lookup("abc", 1_000));
        assertFalse(cache.lookup("abc", 31 * 60_000L));
        assertEquals(1, cache.hits());
        assertEquals(2, cache.misses());
        assertEquals(1, cache.missByExpiry());
        assertEquals(1, cache.missByUnknownPrefix());
    }

    @Test
    @DisplayName("前缀不同就是不同条目 —— 缓存按字节前缀匹配,不按语义")
    void differentPrefixIsDifferentEntry() {
        PrefixCache cache = PrefixCache.withTtlMinutes(30);
        cache.lookup("h1", 0);
        assertFalse(cache.lookup("h2", 10));
        assertTrue(cache.lookup("h1", 20));
        assertEquals(2, cache.trackedPrefixes());
    }

    @Test
    @DisplayName("路由:工具/召回/轮次越多,打分越高,档位单调不降")
    void routerIsMonotonic() {
        ModelRouter router = new ModelRouter();
        RouterFeatures small = new RouterFeatures(2, 8, 8, 40, false);
        RouterFeatures mid = new RouterFeatures(5, 13, 13, 48, false);
        RouterFeatures big = new RouterFeatures(9, 20, 20, 60, true);

        assertTrue(router.score(small) < router.score(mid));
        assertTrue(router.score(mid) < router.score(big));
        assertEquals(Tier.SMALL, router.decide(small).tier());
        assertEquals(Tier.LARGE, router.decide(big).tier());
        assertTrue(router.decide(mid).reason().contains("工具"));
    }

    @Test
    @DisplayName("语料可复现:同 seed 两次生成完全一致")
    void corpusIsDeterministic() {
        List<Task> a = TaskCorpus.generate(10, 7L);
        List<Task> b = TaskCorpus.generate(10, 7L);
        assertEquals(a.size(), b.size());
        for (int i = 0; i < a.size(); i++) {
            assertEquals(a.get(i).id(), b.get(i).id());
            assertEquals(a.get(i).requiredEvidence(), b.get(i).requiredEvidence());
            assertEquals(a.get(i).items().size(), b.get(i).items().size());
        }
    }

    @Test
    @DisplayName("难度分布大致是 55/30/15,而且难度与工具数正相关")
    void corpusDifficultyDistribution() {
        List<Task> tasks = TaskCorpus.generate(1_000, 11L);
        long d1 = tasks.stream().filter(t -> t.difficulty() == 1).count();
        long d3 = tasks.stream().filter(t -> t.difficulty() == 3).count();
        assertTrue(d1 > 480 && d1 < 620, "难度 1 占比 " + d1);
        assertTrue(d3 > 100 && d3 < 200, "难度 3 占比 " + d3);

        double avgToolsD1 = tasks.stream().filter(t -> t.difficulty() == 1)
                .mapToInt(Task::toolCount).average().orElse(0);
        double avgToolsD3 = tasks.stream().filter(t -> t.difficulty() == 3)
                .mapToInt(Task::toolCount).average().orElse(0);
        assertTrue(avgToolsD3 > avgToolsD1 + 3, "难度与工具数应正相关");
    }
}
