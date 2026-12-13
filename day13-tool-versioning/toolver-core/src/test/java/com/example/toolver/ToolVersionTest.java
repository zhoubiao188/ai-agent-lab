package com.example.toolver;

import com.example.toolver.bench.Pricing;
import com.example.toolver.bench.RetentionBench;
import com.example.toolver.bench.RolloutBench;
import com.example.toolver.bench.RolloutRow;
import com.example.toolver.bench.Strategy;
import com.example.toolver.cache.ChainCache;
import com.example.toolver.cache.Seg;
import com.example.toolver.catalog.ChangeType;
import com.example.toolver.catalog.Layout;
import com.example.toolver.catalog.ToolBlock;
import com.example.toolver.catalog.ToolDef;
import com.example.toolver.catalog.VersionScript;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 13 个用例,锁死文章里的每一条结论。
 *
 * <p>这些断言不是"跑通就行",每一条都对应正文里的一句话。有人想改结论,
 * 先得让它们红。
 */
class ToolVersionTest {

    private static final VersionScript SCRIPT = VersionScript.standard();

    @Test
    @DisplayName("1、版本号放第一段:任何一次变更都让前缀归零")
    void versionFirstKillsEverything() {
        for (int i = 1; i <= SCRIPT.versions(); i++) {
            double r = RetentionBench.retention(SCRIPT, Layout.VERSION_FIRST, i);
            assertEquals(0.0, r, 0.0001, "第 " + i + " 次变更应当让版本号前的所有前缀失效");
        }
    }

    @Test
    @DisplayName("2、版本号放尾部:追加式变更几乎无损")
    void appendKeepsAlmostEverything() {
        int checked = 0;
        for (int i = 1; i <= SCRIPT.versions(); i++) {
            if (SCRIPT.changes().get(i - 1).type() != ChangeType.APPEND) {
                continue;
            }
            double r = RetentionBench.retention(SCRIPT, Layout.VERSION_TAIL, i);
            assertTrue(r > 0.99, "追加式变更的保留率应该 >99%,实际 " + r);
            checked++;
        }
        assertTrue(checked >= 15, "剧本里应该有足够多的追加式变更");
    }

    @Test
    @DisplayName("3、重排是最贵的:一次就把工具块打散")
    void reorderIsTheMostExpensive() {
        double append = avgRetention(Layout.VERSION_TAIL, ChangeType.APPEND);
        double reorder = avgRetention(Layout.VERSION_TAIL, ChangeType.REORDER);
        assertTrue(reorder < 0.5, "重排的保留率应该低于 50%,实际 " + reorder);
        assertTrue(append - reorder > 0.4, "追加和重排之间应该差 40 个点以上");
    }

    @Test
    @DisplayName("4、冻结纪律:冻结点段在所有版本里字节完全相同")
    void frozenBlockIsByteIdentical() {
        String first = SCRIPT.block(0, Layout.FROZEN_CONTRACT, false).frozenDigest();
        for (int v = 1; v <= SCRIPT.versions(); v++) {
            assertEquals(first, SCRIPT.block(v, Layout.FROZEN_CONTRACT, false).frozenDigest(),
                    "第 " + v + " 版的冻结点被改动了 —— 纪律破了");
        }
    }

    @Test
    @DisplayName("5、没有冻结纪律时,冻结点一定会被顺手改掉")
    void withoutContractCoreGetsTouched() {
        String first = SCRIPT.block(0, Layout.VERSION_TAIL, false).frozenDigest();
        boolean changed = false;
        for (int v = 1; v <= SCRIPT.versions(); v++) {
            if (!first.equals(SCRIPT.block(v, Layout.VERSION_TAIL, false).frozenDigest())) {
                changed = true;
                break;
            }
        }
        assertTrue(changed, "60 天里居然一次都没改到 12 个入口,这个剧本不真实");
        assertTrue(SCRIPT.deferred(Layout.FROZEN_CONTRACT, false) > 0, "冻结纪律应该挡下一些变更");
    }

    @Test
    @DisplayName("6、删除会在中间挖洞:保留率随位置下降")
    void deleteBreaksInTheMiddle() {
        double del = avgRetention(Layout.VERSION_TAIL, ChangeType.DELETE);
        assertTrue(del < 0.95, "删除的保留率应该明显低于 100%,实际 " + del);
    }

    @Test
    @DisplayName("7、墓碑:被删的工具在新版本里仍然可调")
    void tombstoneKeepsCallable() {
        int idx = -1;
        for (int i = 0; i < SCRIPT.changes().size(); i++) {
            if (SCRIPT.changes().get(i).type() == ChangeType.DELETE
                    && !SCRIPT.changes().get(i).targetId().endsWith(".query")) {
                idx = i + 1;
                break;
            }
        }
        assertTrue(idx > 0, "剧本里应该至少有一次删除");
        String id = SCRIPT.changes().get(idx - 1).targetId();
        ToolBlock hard = SCRIPT.block(idx, Layout.FROZEN_DEPRECATED_TAIL, false);
        ToolBlock tomb = SCRIPT.block(idx, Layout.FROZEN_DEPRECATED_TAIL, true);
        assertFalse(hard.callable(id), "不留墓碑时工具应该真的没了");
        assertTrue(tomb.callable(id), "留墓碑时工具应该还能调");
        assertTrue(tomb.find(id).deprecated(), "墓碑必须带弃用标记");
    }

    @Test
    @DisplayName("8、前缀缓存:段序第一处不同之后全部不可达")
    void prefixStopsAtFirstMismatch() {
        List<Seg> a = List.of(new Seg("a", 100), new Seg("b", 100), new Seg("c", 100));
        List<Seg> b = List.of(new Seg("a", 100), new Seg("x", 100), new Seg("c", 100));
        assertEquals(100, ChainCache.commonPrefix(a, b));
        ChainCache cache = new ChainCache(1_000);
        cache.access("a", 100);
        assertEquals(100, cache.access("a", 100));
        assertEquals(-1, cache.access("z", 10), "没写过的 key 必须是不命中");
    }

    @Test
    @DisplayName("9、缓存容量会淘汰:老版本的块不会永远躺着")
    void cacheEvicts() {
        ChainCache cache = new ChainCache(300);
        for (int i = 0; i < 10; i++) {
            cache.access("k" + i, 100);
        }
        assertTrue(cache.evictions() > 0, "容量 300 装 10 个 100 token 的块,必须发生淘汰");
        assertTrue(cache.usedTokens() <= 300);
    }

    @Test
    @DisplayName("10、价格模型:命中缓存的那部分便宜十倍")
    void cachedIsTenTimesCheaper() {
        double cachedCost = Pricing.cost(0, 1_000_000);
        double rawCost = Pricing.cost(1_000_000, 0);
        assertEquals(10.0, Math.round(rawCost / (cachedCost - Pricing.ASSISTANT_TOKENS * Pricing.OUTPUT_PER_TOKEN)), 1.0);
    }

    @Test
    @DisplayName("11、发布策略:每一步都应该比上一步便宜")
    void ladderIsMonotonic() {
        List<Strategy> ladder = Strategy.ladder();
        RolloutRow prev = null;
        for (Strategy st : ladder) {
            RolloutRow row = RolloutBench.run(st);
            if (prev != null) {
                assertTrue(row.costPer1k() <= prev.costPer1k() + 0.35,
                        st.name() + " 应该不比上一步贵: " + row.costPer1k() + " vs " + prev.costPer1k());
            }
            prev = row;
        }
        // 钱这条线只有三档:S0/S1 一批、S2 之后一批、mS6 = S2 之后再没降过。
        // 这不是模型没做细,是这批开关里只有一个在省钱 —— 剩下的买的是别的东西。
        double s0 = RolloutBench.run(Strategy.ladder().get(0)).costPer1k();
        assertTrue(prev.costPer1k() < s0 * 0.40,
                "最优策略应该只花 S0 的四成:" + prev.costPer1k() + " vs " + s0);
        double s1 = RolloutBench.run(Strategy.ladder().get(1)).costPer1k();
        double s2 = RolloutBench.run(Strategy.ladder().get(2)).costPer1k();
        assertTrue(s1 > s2 * 2, "钉版本这一步应该让账单腰斩以上:" + s1 + " vs " + s2);
    }

    @Test
    @DisplayName("12、钉版本能挡住发布期掉命中,但代价是 pin 错误")
    void pinTradesErrorsForCache() {
        RolloutRow free = RolloutBench.run(new Strategy("free", Layout.VERSION_TAIL, false, 1, false, 100, 0, ""));
        RolloutRow pinned = RolloutBench.run(new Strategy("pin", Layout.VERSION_TAIL, true, 1, false, 100, 0, ""));
        assertTrue(pinned.hitPct() > free.hitPct(), "钉版本的命中率必须高于不钉");
        assertTrue(pinned.pinErr() > 0, "钉版本又没有墓碑,就一定有老会话调不到工具");
    }

    @Test
    @DisplayName("13、灰度必须先钉版本,否则越灰度越贵")
    void grayNeedsPin() {
        RolloutRow grayFree = RolloutBench.run(new Strategy("g-free", Layout.FROZEN_DEPRECATED_TAIL, false, 7, true, 5, 3, ""));
        RolloutRow grayPin = RolloutBench.run(new Strategy("g-pin", Layout.FROZEN_DEPRECATED_TAIL, true, 7, true, 5, 3, ""));
        RolloutRow fullPin = RolloutBench.run(new Strategy("all-pin", Layout.FROZEN_DEPRECATED_TAIL, true, 7, true, 100, 0, ""));
        assertTrue(grayFree.costPer1k() > grayPin.costPer1k(), "不钉版本的灰度一定比钉版本贵");
        assertTrue(grayPin.costPer1k() <= fullPin.costPer1k() + 0.5, "钉版本之后,灰度不该比全量明显更贵");
    }

    private static double avgRetention(Layout layout, ChangeType type) {
        double sum = 0;
        int n = 0;
        for (int i = 1; i <= SCRIPT.versions(); i++) {
            if (SCRIPT.changes().get(i - 1).type() != type) {
                continue;
            }
            sum += RetentionBench.retention(SCRIPT, layout, i);
            n++;
        }
        return n == 0 ? 0 : sum / n;
    }

    @Test
    @DisplayName("14、冻结点是公共前缀:所有会话共享那 1,460 token")
    void frozenTokensAreShared() {
        ToolBlock b = SCRIPT.block(10, Layout.FROZEN_CONTRACT, false);
        assertTrue(b.frozenTokens() > 1_000, "12 个入口应该占 1,000 token 以上,实际 " + b.frozenTokens());
        List<ToolDef> s1 = b.subset(1, 20);
        List<ToolDef> s2 = b.subset(2, 20);
        List<Seg> h1 = b.head(s1);
        List<Seg> h2 = b.head(s2);
        assertEquals(b.frozenTokens(), ChainCache.commonPrefix(h1, h2),
                "两个不同会话的公共前缀应该恰好等于冻结点那段");
    }
}
