package com.example.ctx;

import com.example.ctx.ctx.Assembly;
import com.example.ctx.ctx.Assembler;
import com.example.ctx.ctx.Budget;
import com.example.ctx.ctx.ContextItem;
import com.example.ctx.ctx.Kind;
import com.example.ctx.ctx.Policy;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AssemblerTest {

    private static List<ContextItem> sample() {
        List<ContextItem> items = new ArrayList<>();
        items.add(new ContextItem("sys", Kind.SYSTEM, "系统提示词", 600, 0));
        items.add(new ContextItem("tool:02", Kind.TOOL_SCHEMA, "工具 2", 120, 0));
        items.add(new ContextItem("tool:01", Kind.TOOL_SCHEMA, "工具 1", 120, 0));
        items.add(new ContextItem("mem", Kind.MEMORY, "记忆", 300, 0));
        for (int i = 0; i < 12; i++) {
            items.add(new ContextItem("KB-" + i, Kind.RETRIEVAL, "片段 " + i, 200, i));
        }
        for (int i = 0; i < 8; i++) {
            items.add(new ContextItem("turn:" + i, Kind.TURN, "轮次 " + i, 300, 8 - i));
        }
        items.add(new ContextItem("q", Kind.QUESTION, "问题", 50, 0));
        return items;
    }

    @Test
    @DisplayName("预算必须被守住,但系统提示词和问题永远在")
    void keepsPinnedWithinBudget() {
        Assembly a = new Assembler(Budget.of(1_500), Policy.PRIORITY).assemble(sample());
        assertTrue(a.tokens() <= 1_500, "实际 " + a.tokens());
        assertTrue(a.presenceOf("sys") == Assembly.Presence.FULL);
        assertTrue(a.presenceOf("q") == Assembly.Presence.FULL);
        assertTrue(a.savedTokens() > 0);
    }

    @Test
    @DisplayName("尾部截断保住提示词和问题,但一定先砍记忆摘要与检索")
    void tailDropsMemoryNotSystem() {
        Assembly a = new Assembler(Budget.of(2_000), Policy.TAIL).assemble(sample());
        assertEquals(Assembly.Presence.FULL, a.presenceOf("sys"));
        assertEquals(Assembly.Presence.FULL, a.presenceOf("q"));
        assertEquals(Assembly.Presence.ABSENT, a.presenceOf("mem"));
        assertTrue(a.droppedCount(Kind.RETRIEVAL) > 5, "检索片段应该被大量丢弃");
    }

    @Test
    @DisplayName("摘要档:被分类上限淘汰的检索片段要以 DEGRADED 形态活下来")
    void summaryKeepsEvidenceAsDegraded() {
        Assembly a = new Assembler(Budget.of(3_200), Policy.PRIORITY_SUMMARY).assemble(sample());
        assertNotNull(a.summary());
        assertFalse(a.degradedIds().isEmpty());
        String any = a.degradedIds().iterator().next();
        assertEquals(Assembly.Presence.DEGRADED, a.presenceOf(any));
        assertTrue(a.tokens() <= 3_200);
    }

    @Test
    @DisplayName("纯淘汰档不生成摘要:省下的 token 换成了丢掉的证据")
    void priorityDoesNotSummarize() {
        Assembly a = new Assembler(Budget.of(3_200), Policy.PRIORITY).assemble(sample());
        assertEquals(null, a.summary());
        assertTrue(a.degradedIds().isEmpty());
    }

    @Test
    @DisplayName("稳定前缀:工具 Schema 按 id 排序押到最前,前缀 token 覆盖整段")
    void stablePrefixOrdering() {
        Assembly a = new Assembler(Budget.of(3_200), Policy.STABLE_PREFIX).assemble(sample());
        assertEquals(Kind.SYSTEM, a.kept().get(0).kind());
        List<String> toolIds = a.kept().stream().filter(i -> i.kind() == Kind.TOOL_SCHEMA)
                .map(ContextItem::id).toList();
        assertEquals(List.of("tool:01", "tool:02"), toolIds, "工具顺序必须与插入顺序无关");
        assertTrue(a.prefixTokens() >= 840, "前缀至少覆盖系统提示词 + 两个工具");
        assertEquals(a.kept().get(a.kept().size() - 1).kind(), Kind.QUESTION);
    }

    @Test
    @DisplayName("同一个输入跑两次,前缀哈希必须相同;系统提示词里加个追踪号就变了")
    void prefixHashIsStable() {
        Assembler asm = new Assembler(Budget.of(3_200), Policy.STABLE_PREFIX);
        String h1 = asm.assemble(sample()).prefixHash();
        String h2 = asm.assemble(sample()).prefixHash();
        assertEquals(h1, h2);

        List<ContextItem> withNonce = sample();
        ContextItem sys = withNonce.get(0);
        withNonce.set(0, new ContextItem(sys.id(), Kind.SYSTEM, sys.text() + " 追踪号:abc",
                sys.tokens() + 12, 0));
        String h3 = asm.assemble(withNonce).prefixHash();
        assertFalse(h1.equals(h3), "追踪号进了前缀,哈希就该变 —— 这就是缓存归零的那一下");
    }

    @Test
    @DisplayName("全量直塞不改动任何片段")
    void fullKeepsEverything() {
        Assembly a = new Assembler(Budget.of(1_000), Policy.FULL).assemble(sample());
        assertEquals(sample().size(), a.kept().size());
        assertEquals(0, a.savedTokens());
    }
}
