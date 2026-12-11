package com.example.ctx.ctx;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 上下文装配器。
 *
 * <p>四个动作,顺序不能换:排序 → 装填 → 降级 → 重排。
 *
 * <p>为什么"重排"要放在最后?因为前缀缓存只认<b>开头连续的一段字节</b>。装配过程中
 * 一定会把稳定片段(系统提示词、工具 Schema)和动态片段(检索、历史)混在一起,
 * 所以必须在最后一步把稳定的那段押到最前面,并且保证它的内容逐字节可复现
 * —— 排序键里带 {@code HashMap} 的遍历顺序、带时间戳、带随机 id,缓存当场归零。
 */
public final class Assembler {

    /** 必留片段:砍掉它们不算"省预算",算"答非所问"。 */
    private static final Set<Kind> PINNED = Set.of(Kind.SYSTEM, Kind.QUESTION);

    private final Budget budget;
    private final Policy policy;

    public Assembler(Budget budget, Policy policy) {
        this.budget = budget;
        this.policy = policy;
    }

    public Assembly assemble(List<ContextItem> items) {
        int rawTokens = items.stream().mapToInt(ContextItem::tokens).sum();
        return switch (policy) {
            case FULL -> assembleFull(items, rawTokens);
            case TAIL -> assembleTail(items, rawTokens);
            case PRIORITY, PRIORITY_SUMMARY, STABLE_PREFIX -> assembleRanked(items, rawTokens);
        };
    }

    // ---------------------------------------------------------------- FULL

    private Assembly assembleFull(List<ContextItem> items, int rawTokens) {
        return finish(items, List.of(), null, Set.of(), rawTokens);
    }

    // ---------------------------------------------------------------- TAIL

    /**
     * 尾部截断:从最新一条往回装,装不下就停。
     *
     * <p>保护 SYSTEM 和 QUESTION —— 真实实现都会这么做,提示词和问题由框架单独传,
     * 被截的永远是"中间那些"。
     *
     * <p>所以这个策略的失败模式非常固定:<b>它砍掉的一定是最早的动态片段</b>。
     * 而检索结果按相关度排在第 2~7 位、历史对话排在最后 —— 于是每一轮被砍的都是证据。
     * 线上表现是:短对话一切正常,一旦历史超过窗口,模型开始"凭记忆瞎编",
     * 而日志里看不出任何异常。
     */
    private Assembly assembleTail(List<ContextItem> items, int rawTokens) {
        List<ContextItem> keptRev = new ArrayList<>();
        List<Assembly.Dropped> dropped = new ArrayList<>();
        int used = 0;
        for (int i = items.size() - 1; i >= 0; i--) {
            ContextItem item = items.get(i);
            boolean pinned = PINNED.contains(item.kind());
            if (pinned || used + item.tokens() <= budget.maxTokens()) {
                keptRev.add(item);
                used += item.tokens();
            } else {
                dropped.add(new Assembly.Dropped(item, Assembly.Reason.BUDGET));
            }
        }
        List<ContextItem> kept = new ArrayList<>(keptRev);
        java.util.Collections.reverse(kept);
        return finish(kept, dropped, null, Set.of(), rawTokens);
    }

    // ------------------------------------------------------ PRIORITY 系列

    private Assembly assembleRanked(List<ContextItem> items, int rawTokens) {
        List<Indexed> ranked = new ArrayList<>();
        for (int i = 0; i < items.size(); i++) {
            ranked.add(new Indexed(items.get(i), i));
        }
        // 分数降序 → 稳定片段优先 → 原文位置升序(让输出可复现)→ id
        ranked.sort(Comparator.comparingInt((Indexed x) -> x.item.score()).reversed()
                .thenComparing(x -> !x.item.kind().stable())
                .thenComparingInt(x -> x.index)
                .thenComparing(x -> x.item.id()));

        Map<Kind, Integer> usedByKind = new EnumMap<>(Kind.class);
        List<Indexed> kept = new ArrayList<>();
        List<Assembly.Dropped> dropped = new ArrayList<>();
        int used = 0;

        for (Indexed x : ranked) {
            ContextItem item = x.item;
            boolean pinned = PINNED.contains(item.kind());
            if (pinned) {
                kept.add(x);
                used += item.tokens();
                usedByKind.merge(item.kind(), item.tokens(), Integer::sum);
                continue;
            }
            if (used + item.tokens() > budget.maxTokens()) {
                dropped.add(new Assembly.Dropped(item, Assembly.Reason.BUDGET));
                continue;
            }
            int cap = budget.capOf(item.kind());
            if (usedByKind.getOrDefault(item.kind(), 0) + item.tokens() > cap) {
                dropped.add(new Assembly.Dropped(item, Assembly.Reason.KIND_CAP));
                continue;
            }
            kept.add(x);
            used += item.tokens();
            usedByKind.merge(item.kind(), item.tokens(), Integer::sum);
        }

        // 恢复原文顺序(按原 index),保证 prompt 里"系统 → 工具 → 记忆 → 检索 → 历史 → 问题"
        kept.sort(Comparator.comparingInt(x -> x.index));

        ContextItem summary = null;
        Set<String> degraded = new HashSet<>();
        if (policy != Policy.PRIORITY) {
            List<ContextItem> lostRetrieval = new ArrayList<>(dropped.stream()
                    .filter(d -> d.item().kind() == Kind.RETRIEVAL)
                    .map(Assembly.Dropped::item)
                    .toList());
            if (!lostRetrieval.isEmpty()) {
                int summaryTokens = Math.min(180, 24 + 10 * lostRetrieval.size());
                // 摘要也需要地方放。没有余量就从得分最低的非必留片段里挤 ——
                // 这一步是"压缩"和"白丢"的分界线,不做它,摘要就永远进不来。
                while (used + summaryTokens > budget.maxTokens()) {
                    Indexed victim = kept.stream()
                            .filter(x -> !PINNED.contains(x.item.kind()))
                            .min(Comparator.comparingInt(x -> x.item.score()))
                            .orElse(null);
                    if (victim == null) {
                        break;
                    }
                    kept.remove(victim);
                    used -= victim.item.tokens();
                    dropped.add(new Assembly.Dropped(victim.item, Assembly.Reason.POLICY));
                    if (victim.item.kind() == Kind.RETRIEVAL) {
                        lostRetrieval.add(victim.item);
                    }
                }
                if (used + summaryTokens <= budget.maxTokens()) {
                    StringBuilder text = new StringBuilder("以下片段已压缩为要点:");
                    lostRetrieval.forEach(it -> text.append(it.id()).append(' '));
                    summary = new ContextItem("sum:retrieval", Kind.SUMMARY,
                            text.toString().trim(), summaryTokens, 0);
                    lostRetrieval.forEach(it -> degraded.add(it.id()));
                    used += summaryTokens;
                }
            }
        }

        List<Indexed> finalKept = new ArrayList<>(kept);
        if (summary != null) {
            // 摘要要贴在检索区块前面,而不是文档末尾 —— 它是"被压缩的检索",不是结论。
            int retrievalStart = 0;
            for (int i = 0; i < items.size(); i++) {
                if (items.get(i).kind() == Kind.RETRIEVAL) {
                    retrievalStart = Math.max(0, i - 1);
                    break;
                }
            }
            finalKept.add(new Indexed(summary, retrievalStart));
            finalKept.sort(Comparator.comparingInt(x -> x.index));
        }

        List<ContextItem> ordered;
        if (policy == Policy.STABLE_PREFIX) {
            ordered = stableFirst(finalKept);
        } else {
            ordered = finalKept.stream().map(x -> x.item).toList();
        }
        return finish(ordered, dropped, summary, degraded, rawTokens);
    }

    /**
     * 稳定片段按 id 排序后押到最前。
     *
     * <p>排序键必须是<b>内容本身</b>(或一个随内容一起存的固定 id),不能是插入顺序。
     * 工具表一旦从 {@code HashMap} 换成 {@code ConcurrentHashMap},或者加了动态发现,
     * 插入顺序就会变 —— 前缀缓存随之失效,而且没人会想到是这里。
     */
    private List<ContextItem> stableFirst(List<Indexed> kept) {
        List<ContextItem> stable = kept.stream()
                .map(x -> x.item)
                .filter(it -> it.kind().stable())
                .sorted(Comparator.comparing(ContextItem::id))
                .toList();
        List<ContextItem> dynamic = kept.stream()
                .map(x -> x.item)
                .filter(it -> !it.kind().stable())
                .toList();
        List<ContextItem> out = new ArrayList<>(stable.size() + dynamic.size());
        out.addAll(stable);
        out.addAll(dynamic);
        return out;
    }

    // ---------------------------------------------------------------- 收尾

    private Assembly finish(List<ContextItem> kept, List<Assembly.Dropped> dropped,
                            ContextItem summary, Set<String> degraded,
                            int rawTokens) {
        int tokens = kept.stream().mapToInt(ContextItem::tokens).sum();
        int prefixTokens = 0;
        StringBuilder sb = new StringBuilder();
        for (ContextItem item : kept) {
            if (!item.kind().stable()) {
                break;
            }
            prefixTokens += item.tokens();
            sb.append(item.kind()).append(':').append(item.id()).append(':')
                    .append(item.text()).append('\n');
        }
        return new Assembly(kept, dropped, summary, degraded, rawTokens, tokens,
                prefixTokens, sha256(sb.toString()));
    }

    static String sha256(String s) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(s.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (int i = 0; i < 8; i++) {
                hex.append(String.format("%02x", digest[i]));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** 排序时随身带着原位置,重排回原文顺序全靠它。 */
    private record Indexed(ContextItem item, int index) {
    }

    /** 给演示页用:把装配结果摊平成前端好画的结构。 */
    public static Map<String, Object> describe(Assembly a) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("rawTokens", a.rawTokens());
        out.put("tokens", a.tokens());
        out.put("savedTokens", a.savedTokens());
        out.put("savedRatio", Math.round(a.savedRatio() * 1000) / 1000.0);
        out.put("prefixTokens", a.prefixTokens());
        out.put("prefixHash", a.prefixHash());
        List<Map<String, Object>> kept = new ArrayList<>();
        for (ContextItem it : a.kept()) {
            kept.add(Map.of("id", it.id(), "kind", it.kind().name(), "tokens", it.tokens(),
                    "stable", it.kind().stable(), "text", it.text()));
        }
        List<Map<String, Object>> dropped = new ArrayList<>();
        for (Assembly.Dropped d : a.dropped()) {
            dropped.add(Map.of("id", d.item().id(), "kind", d.item().kind().name(),
                    "tokens", d.item().tokens(), "reason", d.reason().name()));
        }
        out.put("kept", kept);
        out.put("dropped", dropped);
        return out;
    }
}
