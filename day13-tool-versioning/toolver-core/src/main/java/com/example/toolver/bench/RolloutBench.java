package com.example.toolver.bench;

import com.example.toolver.cache.ChainCache;
import com.example.toolver.catalog.Change;
import com.example.toolver.catalog.Layout;
import com.example.toolver.catalog.ToolBlock;
import com.example.toolver.catalog.ToolDef;
import com.example.toolver.catalog.VersionScript;
import com.example.toolver.util.Rng;
import com.example.toolver.util.Stats;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 发布实验:60 天、每天 10,000 轮、6,000 个活会话,七种发布策略。
 *
 * <p>这个实验只回答一个问题:<b>工具块改一次,谁付钱。</b>
 *
 * <p>几个建模决定,写清楚免得读者以为数字是天上掉的:
 *
 * <p><b>1、</b> 会话是长命的。Agent 产品的会话不是"聊完就关" —— 它挂在
 * Redis 里(Day 02),一个会话活几天、几十轮很正常。所以任意时刻都有 6,000 个
 * 活会话,每个都拖着自己的工具块和一段历史。这是发布成本能到"一天账单"量级的前提。
 *
 * <p><b>2、</b> 工具块是<b>会话级</b>的,不是全局一份。Day 12 的粘性工具集意味着
 * 每个会话挑 20 个工具用到底。于是"发布一次"要废掉的不是一份工具块,是 6,000 份。
 *
 * <p><b>3、</b> 缓存按最长公共前缀命中,容量 64M token 块级 LRU。所以老版本的
 * 工具块不会被"清掉",它会继续占着容量直到被挤出去 —— 版本泄漏的代价是真金白银。
 *
 * <p><b>4、</b> 所有随机都走 SplitMix64 且按 (种子, 会话, 轮次) 播种,换一个策略
 * 同一轮抽到的数不变,七行才可比。
 */
public final class RolloutBench {

    public static final int DAYS = VersionScript.DAYS;
    public static final int REQUESTS_PER_DAY = 10_000;
    public static final int LIVE_TARGET = 6_000;
    public static final int TTL_DAYS = 5;
    public static final int SUBSET = 20;
    public static final int HISTORY_CAP = 5_000;
    public static final long SEED = VersionScript.SEED;
    public static final long CACHE_TOKENS = 64_000_000L;

    /** 每轮"这个工具已经被删了,但会话还在调"的概率,按"窗口内被删的工具数"折算。 */
    private static final double PIN_ERR_PER_DELETED = 0.008;

    private static final String SYS_KEY = "sys";
    private static final String[] VER_KEYS = new String[VersionScript.DAYS + 2];

    static {
        for (int i = 0; i < VER_KEYS.length; i++) {
            VER_KEYS[i] = "ver:v" + i;
        }
    }

    private RolloutBench() {
    }

    public record Release(int day, int from, int to) {
    }

    private static final class Live {
        final int id;
        final String histKey;
        final List<String> subsetIds;
        final List<ToolDef> subsetFallback;
        String subsetKey;
        int subsetTokens;
        int keyVersion = -1;
        int version;
        int lastDay;
        int history;
        int turns;

        Live(int id, List<ToolDef> subset, int version, int day) {
            this.id = id;
            this.subsetFallback = List.copyOf(subset);
            this.subsetIds = subset.stream().map(ToolDef::id).toList();
            this.version = version;
            this.lastDay = day;
            this.histKey = "y:" + id;
            this.subsetKey = "s:" + id;
        }

        /** 子集指纹只在这个会话换版本时重算 —— 版本内它是稳定的。 */
        void refresh(ToolBlock b) {
            List<ToolDef> resolved = b.resolve(subsetIds, subsetFallback);
            int tk = 0;
            for (ToolDef t : resolved) {
                tk += t.tokens();
            }
            subsetTokens = tk;
            subsetKey = "s:" + id + ":" + ToolBlock.digestOf(resolved);
            keyVersion = version;
        }
    }

    public static List<RolloutRow> runAll() {
        List<RolloutRow> out = new ArrayList<>();
        for (Strategy s : Strategy.ladder()) {
            out.add(run(s));
        }
        return out;
    }

    public static RolloutRow run(Strategy st) {
        VersionScript script = VersionScript.standard();
        List<Release> releases = plan(script, st.batchDays());
        Map<Integer, Integer> versionOfDay = versionOfDay(releases);
        Map<Long, ToolBlock> blocks = new HashMap<>();

        ChainCache cache = new ChainCache(CACHE_TOKENS);
        List<Live> live = new ArrayList<>(LIVE_TARGET + 2_000);
        Map<Long, Integer> deletedMemo = new HashMap<>();

        long totalTokens = 0;
        long cachedTokens = 0;
        long deployTokens = 0;
        long deployCached = 0;
        double cost = 0;
        long turns = 0;
        int pinErr = 0;
        long rebuildTokens = 0;
        int nextId = 0;
        int maxVersions = 1;
        List<Long> latencies = new ArrayList<>(REQUESTS_PER_DAY);

        for (int day = 0; day < DAYS; day++) {
            int currentVersion = versionOfDay.getOrDefault(day, 0);
            Release release = latest(releases, day);
            boolean postRelease = release != null && day - release.day() <= 1;

            // 1、清掉僵尸会话:超过 TTL 没动静的会话,Redis 里也过期了。
            final int today = day;
            live.removeIf(s -> today - s.lastDay > TTL_DAYS);
            // 2、补新会话到目标水位。
            while (live.size() < LIVE_TARGET) {
                int v = assignVersion(st, release, day, nextId);
                ToolBlock b = block(script, blocks, v, st);
                live.add(new Live(nextId++, b.subset(SEED + 7_919L * nextId, SUBSET), v, day));
            }

            Set<Integer> versionsToday = new HashSet<>();
            for (int r = 0; r < REQUESTS_PER_DAY; r++) {
                Live s = live.get(Rng.pick(SEED, live.size(), day, r * 31L + 7));
                s.turns++;
                s.lastDay = day;

                double draw = Rng.of(SEED, s.id, s.turns, day);
                int v = st.pin() ? s.version : followVersion(st, release, day, draw);
                s.version = v;

                ToolBlock b = block(script, blocks, v, st);
                if (s.keyVersion != v) {
                    s.refresh(b);
                }
                versionsToday.add(v);

                int frozenTokens = b.frozenTokens();
                int headTokens = frozenTokens + s.subsetTokens + 4;
                int hist = s.history;
                int total = headTokens + Pricing.SYSTEM_TOKENS + hist + 60;

                // 前缀命中:严格按段序,而且 key 是"从第 0 个字节到这一段末尾"的链式指纹。
                // 这就是真实前缀缓存:段本身没变、但它前面变了一个字节,它一样不可达。
                Chain chain = new Chain(cache);
                if (st.layout().versionAtFront()) {
                    chain.seg(VER_KEYS[v], 4);
                }
                chain.seg("f:" + b.frozenDigest(), frozenTokens);
                chain.seg(s.subsetKey, s.subsetTokens);
                if (!st.layout().versionAtFront()) {
                    chain.seg(VER_KEYS[v], 4);
                }
                chain.seg(SYS_KEY, Pricing.SYSTEM_TOKENS);
                chain.seg(s.histKey, hist);

                int cached = chain.cached;
                int uncached = total - cached;
                cost += Pricing.cost(uncached, cached);
                latencies.add(Pricing.latency(uncached, cached));
                totalTokens += total;
                cachedTokens += cached;
                if (postRelease) {
                    deployTokens += total;
                    deployCached += cached;
                }
                if (hist > 0 && cached < headTokens + hist) {
                    rebuildTokens += headTokens + hist - Math.min(cached, headTokens + hist);
                }

                // 老版本会话调一个已经被删掉的工具:线上表现是一次 500。
                if (!st.tombstone() && s.version < currentVersion) {
                    long memoKey = s.version * 1_000L + currentVersion;
                    Integer del = deletedMemo.get(memoKey);
                    if (del == null) {
                        del = deleted(script, st.layout(), s.version, currentVersion);
                        deletedMemo.put(memoKey, del);
                    }
                    if (del > 0 && draw < del * PIN_ERR_PER_DELETED) {
                        pinErr++;
                    }
                }

                s.history = Math.min(HISTORY_CAP, hist + Pricing.TURN_GROWTH);
                turns++;
            }
            maxVersions = Math.max(maxVersions, versionsToday.size());
        }

        return new RolloutRow(
                st.name(),
                st.layout().name(),
                st.pin(),
                st.batchDays(),
                releases.size(),
                (int) turns,
                Stats.pct(cachedTokens / (double) totalTokens),
                deployTokens == 0 ? 0 : Stats.pct(deployCached / (double) deployTokens),
                Stats.round(cost * 1000.0 / turns),
                Stats.round(releases.isEmpty() ? 0 : rebuildTokens * Pricing.INPUT_PER_TOKEN / releases.size()),
                pinErr,
                Stats.round(pinErr * 1000.0 / turns),
                maxVersions,
                (int) Math.round(totalTokens / (double) turns),
                Stats.avgLong(latencies),
                Stats.p95(latencies));
    }

    /**
     * 一条前缀链。
     *
     * <p>每一段的缓存 key 不是段自己的指纹,而是"前缀指纹 + 段指纹"再哈希一遍。
     * 这不是实现细节,这就是前缀缓存的定义:第 i 段能不能命中,取决于第 0..i 段
     * 的字节是不是<b>逐字节</b>和上次一样。只要前面动了一个字节,这一段即便内容
     * 完全没变,也已经"换了个位置",不可能再命中。
     *
     * <p>用哈希而不是把字符串接起来,是因为一个不钉版本的系统里,"版本 x 会话 x 段"
     * 会组合出几十万个不同的链,拼字符串会把堆吃光。
     */
    private static final class Chain {
        private final ChainCache cache;
        private String prefix = "";
        private int cached;
        private boolean broken;

        Chain(ChainCache cache) {
            this.cache = cache;
        }

        void seg(String key, int tokens) {
            prefix = mix(prefix, key);
            int hit = cache.access(prefix, tokens);
            if (hit > 0 && !broken) {
                cached += hit;
            } else {
                broken = true;
            }
        }

        /** 64 位 FNV-1a:够用,而且不依赖任何第三方库。 */
        private static String mix(String prefix, String key) {
            long h = 0xcbf29ce484222325L;
            for (int i = 0; i < prefix.length(); i++) {
                h = (h ^ prefix.charAt(i)) * 0x100000001b3L;
            }
            h = (h ^ '/') * 0x100000001b3L;
            for (int i = 0; i < key.length(); i++) {
                h = (h ^ key.charAt(i)) * 0x100000001b3L;
            }
            h ^= h >>> 33;
            h *= 0xff51afd7ed558ccdL;
            h ^= h >>> 33;
            return Long.toHexString(h);
        }
    }

    private static int deleted(VersionScript script, Layout layout, int from, int to) {
        ToolBlock a = script.block(from, layout, false);
        ToolBlock b = script.block(to, layout, false);
        int n = 0;
        for (String id : a.ids()) {
            if (!b.callable(id)) {
                n++;
            }
        }
        return n;
    }

    private static ToolBlock block(VersionScript script, Map<Long, ToolBlock> cache, int v, Strategy st) {
        long k = v * 10L + (st.tombstone() ? 1 : 0);
        ToolBlock b = cache.get(k);
        if (b == null) {
            b = script.block(v, st.layout(), st.tombstone());
            cache.put(k, b);
        }
        return b;
    }

    /** 变更窗口:合主干的天天有,发版按 batchDays 攒一次。 */
    public static List<Release> plan(VersionScript script, int batchDays) {
        List<Release> out = new ArrayList<>();
        int prev = 0;
        for (int day = 1; day <= DAYS; day++) {
            if (day % batchDays != 0 && day != DAYS) {
                continue;
            }
            int to = 0;
            for (Change c : script.changes()) {
                if (c.day() <= day) {
                    to++;
                }
            }
            if (to > prev) {
                out.add(new Release(day, prev, to));
                prev = to;
            }
        }
        return out;
    }

    private static Map<Integer, Integer> versionOfDay(List<Release> releases) {
        Map<Integer, Integer> m = new LinkedHashMap<>();
        int idx = 0;
        int v = 0;
        for (int day = 0; day < DAYS; day++) {
            while (idx < releases.size() && releases.get(idx).day() <= day) {
                v = releases.get(idx).to();
                idx++;
            }
            m.put(day, v);
        }
        return m;
    }

    private static Release latest(List<Release> releases, int day) {
        Release found = null;
        for (Release r : releases) {
            if (r.day() <= day) {
                found = r;
            } else {
                break;
            }
        }
        return found;
    }

    /** 新会话进哪个版本:灰度窗口内按比例,窗口外直接进当前版本。 */
    public static int assignVersion(Strategy st, Release r, int day, int sid) {
        if (r == null) {
            return 0;
        }
        if (st.gray() && day < r.day() + st.grayDays()) {
            return Rng.of(SEED, sid, day, 5) < st.grayShare() ? r.to() : r.from();
        }
        return r.to();
    }

    /** 不钉版本的会话:每轮都跟当前发布版本;灰度期内按比例在两个版本间横跳。 */
    private static int followVersion(Strategy st, Release r, int day, double draw) {
        if (r == null) {
            return 0;
        }
        if (st.gray() && day < r.day() + st.grayDays() && draw >= st.grayShare()) {
            return r.from();
        }
        return r.to();
    }

    /** 表格文本,测试与前端共用一份,避免"文章里的数字"和"代码跑出来的数字"对不上。 */
    public static String format(List<RolloutRow> rows) {
        StringBuilder sb = new StringBuilder();
        sb.append(String.format("%-20s %6s %7s %8s %8s %9s %7s %6s%n",
                "策略", "发布", "命中%", "发布期%", "元/千轮", "重建元/次", "pin错", "版本"));
        for (RolloutRow r : rows) {
            sb.append(String.format("%-20s %6d %6.1f%% %7.1f%% %8.2f %9.1f %7d %6d%n",
                    r.name(), r.releases(), r.hitPct(), r.deployHitPct(), r.costPer1k(),
                    r.rebuildYuanPerRelease(), r.pinErr(), r.maxVersions()));
        }
        return sb.toString();
    }
}
