package com.example.toolrag.plan;

import com.example.toolrag.catalog.ToolCatalog;
import com.example.toolrag.catalog.ToolSpec;
import com.example.toolrag.retrieve.Bm25;
import com.example.toolrag.retrieve.Scored;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 工具集规划器。三条规则,代价从低到高:
 *
 * <p><b>1、核心集永远在。</b>12 个通用查询入口排在工具块最前面,这一段永远命中缓存,
 * 也保证模糊追问时模型手里至少有事可做。
 *
 * <p><b>2、核心集在前。</b>12 个通用查询入口排在工具块最前面,它们永远不变,
 * 于是"工具块的前 1450 个 token"永远命中,后面的历史也跟着命中。
 *
 * <p><b>3、能不变就不变。</b>检索信号不够强时整轮沿用上一轮的工具集。
 * 变更次数是这篇文章里最贵的那个指标,也是最容易伤到准确率的那一刀。
 */
public final class ToolSetPlanner {

    /** 粘性阈值:新方案的最高分,必须超过旧工具集最高分的 1/0.65 才值得换。 */
    public static final double STICKY_RATIO = 0.65;

    private final ToolCatalog catalog;
    private final Bm25 index;
    private final PlanConfig cfg;

    private List<ToolSpec> current = List.of();
    private List<String> currentIds = List.of();
    private boolean firstOfSession = true;
    private int retrievals;
    private int changes;
    private int turns;

    public ToolSetPlanner(ToolCatalog catalog, Bm25 index, PlanConfig cfg) {
        this.catalog = catalog;
        this.index = index;
        this.cfg = cfg;
    }

    public PlanConfig config() {
        return cfg;
    }

    /** 会话结束:清掉跨会话状态。统计量不清。 */
    public void resetSession() {
        current = List.of();
        currentIds = List.of();
        firstOfSession = true;
    }

    public int changes() {
        return changes;
    }

    public int turns() {
        return turns;
    }

    public int retrievals() {
        return retrievals;
    }

    public Plan next(String query) {
        turns++;
        if (cfg.full()) {
            return adopt(catalog.tools(), 0);
        }

        Map<String, Double> scores = index.scores(query);
        retrievals++;

        List<Scored> ranked = new ArrayList<>(catalog.size());
        for (ToolSpec t : catalog.tools()) {
            ranked.add(new Scored(t, scores.getOrDefault(t.id(), 0.0)));
        }
        ranked.sort(null);
        double bestNew = ranked.isEmpty() ? 0 : ranked.get(0).score();

        // 检索完全没有信号:换工具只会白丢缓存,原地不动。
        if (bestNew == 0 && !current.isEmpty()) {
            return adopt(current, bestNew);
        }
        if (cfg.sticky() && !current.isEmpty()) {
            double bestCurrent = current.stream()
                    .mapToDouble(t -> scores.getOrDefault(t.id(), 0.0))
                    .max().orElse(0);
            if (bestCurrent > 0 && bestCurrent >= STICKY_RATIO * bestNew) {
                return adopt(current, bestNew);
            }
        }

        List<ToolSpec> selected;
        if (cfg.useCore()) {
            selected = corePlus(ranked);
        } else {
            selected = topK(ranked);
        }
        return adopt(selected, bestNew);
    }

    /** 纯检索模式:top-K,按分数排(对照组)或按 id 排(半对照组)。 */
    private List<ToolSpec> topK(List<Scored> ranked) {
        List<ToolSpec> selected = new ArrayList<>(cfg.k());
        for (Scored s : ranked) {
            if (selected.size() >= cfg.k() || s.score() <= 0) {
                break;
            }
            selected.add(s.tool());
        }
        if (cfg.stableOrder()) {
            selected.sort(Comparator.comparing(ToolSpec::id));
        }
        return selected;
    }

    /** 核心在前(按 id 固定),追加区在后(按 id 排序)。 */
    private List<ToolSpec> corePlus(List<Scored> ranked) {
        List<ToolSpec> out = new ArrayList<>(catalog.core());
        out.sort(Comparator.comparing(ToolSpec::id));
        Set<String> chosen = new HashSet<>();
        for (ToolSpec t : out) {
            chosen.add(t.id());
        }
        List<ToolSpec> extras = new ArrayList<>(cfg.k());
        for (Scored s : ranked) {
            if (extras.size() >= cfg.k() || s.score() <= 0) {
                break;
            }
            if (!chosen.contains(s.tool().id())) {
                extras.add(s.tool());
            }
        }
        extras.sort(Comparator.comparing(ToolSpec::id));
        out.addAll(extras);
        return out;
    }

    /**
     * 缺失重试时的扩容集合:核心 + top40 + 榜首工具的整个域。
     *
     * <p>为什么不干脆上全量:全量重试一次就是 29320 token,十几轮重试的账单
     * 会比省下来的钱多得多。按"域"展开是线上常用的折中 —— 检索错的通常不是
     * 域,而是同一个域里的那个动词。
     */
    public Plan expand(String query) {
        Map<String, Double> scores = index.scores(query);
        List<ToolSpec> selected = new ArrayList<>(catalog.core());
        Set<String> picked = new HashSet<>();
        for (ToolSpec t : selected) {
            picked.add(t.id());
        }
        List<String> ranked = scores.entrySet().stream()
                .sorted(Map.Entry.<String, Double>comparingByValue().reversed())
                .filter(e -> e.getValue() > 0)
                .limit(40)
                .map(Map.Entry::getKey)
                .toList();
        for (String id : ranked) {
            if (picked.add(id)) {
                selected.add(catalog.require(id));
            }
        }
        if (!ranked.isEmpty()) {
            String topDomain = catalog.require(ranked.get(0)).domainKey();
            for (ToolSpec t : catalog.byDomain(topDomain)) {
                if (picked.add(t.id())) {
                    selected.add(t);
                }
            }
        }
        selected.sort(Comparator.comparing(ToolSpec::id));
        return new Plan(List.copyOf(selected), true, 0, 1);
    }

    private Plan adopt(List<ToolSpec> tools, double bestScore) {
        List<String> ids = tools.stream().map(ToolSpec::id).toList();
        boolean changed = !ids.equals(currentIds);
        // 会话首轮不算"变更":它是新会话的必然初始化,不是抖动。
        if (changed && !firstOfSession) {
            changes++;
        }
        firstOfSession = false;
        current = List.copyOf(tools);
        currentIds = ids;
        return new Plan(current, changed, bestScore, 0);
    }
}
