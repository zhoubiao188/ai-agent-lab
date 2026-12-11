package com.example.ctx.ctx;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 装配结果。
 *
 * @param kept        实际送进模型的片段,顺序即最终 prompt 顺序
 * @param dropped     被淘汰的片段与原因
 * @param summary     降级摘要(没有则为 null)
 * @param degradedIds 只以"摘要形态"活下来的检索片段 id
 * @param rawTokens   不设预算时的总 token
 * @param tokens      实际 token
 * @param prefixTokens 开头连续稳定片段的 token 数,也是前缀缓存能覆盖的部分
 * @param prefixHash  这段前缀的哈希。变了就是缓存失效
 */
public record Assembly(List<ContextItem> kept,
                       List<Dropped> dropped,
                       ContextItem summary,
                       Set<String> degradedIds,
                       int rawTokens,
                       int tokens,
                       int prefixTokens,
                       String prefixHash) {

    public enum Reason {
        /** 超总预算 */
        BUDGET,
        /** 超某类片段的上限 */
        KIND_CAP,
        /** 被策略明确排除 */
        POLICY
    }

    public record Dropped(ContextItem item, Reason reason) {
    }

    public enum Presence {
        /** 原文还在 */
        FULL,
        /** 只剩摘要里的一句 */
        DEGRADED,
        /** 彻底没了 */
        ABSENT
    }

    public Assembly {
        kept = List.copyOf(kept);
        dropped = List.copyOf(dropped);
        degradedIds = Set.copyOf(degradedIds);
    }

    public int savedTokens() {
        return Math.max(0, rawTokens - tokens);
    }

    public double savedRatio() {
        return rawTokens == 0 ? 0 : 1.0 - (double) tokens / rawTokens;
    }

    public Presence presenceOf(String evidenceId) {
        for (ContextItem item : kept) {
            if (item.id().equals(evidenceId)) {
                return Presence.FULL;
            }
        }
        return degradedIds.contains(evidenceId) ? Presence.DEGRADED : Presence.ABSENT;
    }

    public Map<Kind, Integer> tokensByKind() {
        Map<Kind, Integer> out = new java.util.EnumMap<>(Kind.class);
        for (ContextItem item : kept) {
            out.merge(item.kind(), item.tokens(), Integer::sum);
        }
        return out;
    }

    public int droppedCount(Kind kind) {
        return (int) dropped.stream().filter(d -> d.item().kind() == kind).count();
    }
}
