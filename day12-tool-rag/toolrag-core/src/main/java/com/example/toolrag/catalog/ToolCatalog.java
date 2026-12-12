package com.example.toolrag.catalog;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 240 个工具的工具目录:12 个域 × 5 个对象 × 4 个动作。
 *
 * <p>用代码生成而不是手写 240 条 JSON,是为了让"工具数量"这个自变量可调。
 * 目录本身是死的(确定性生成,不带随机),所以任何一次评测都能复现。
 */
public final class ToolCatalog {

    /** 动作模板。desc 里刻意混入业务黑话,让 BM25 不会一句 query 就满分。 */
    private record Verb(String key, String label, int params, String descFmt, String[] queryFmt) {
    }

    private static final Verb[] VERBS = {
            new Verb("create", "创建", 4,
                    "创建%s:需要业务主键、幂等键与操作人,成功返回业务编号",
                    new String[]{"帮我新建一条%s", "%s这边要开一个新的"}),
            new Verb("query", "查询", 2,
                    "按编号或条件查询%s,支持分页、时间范围与状态过滤",
                    new String[]{"查一下%s现在什么状态", "%s的记录拉一下"}),
            new Verb("update", "修改", 3,
                    "修改%s的字段,提交前校验状态机,非法迁移直接拒绝",
                    new String[]{"把%s改一下", "%s要换个值"}),
            new Verb("cancel", "撤销", 2,
                    "撤销%s,仅未终态可用,撤销后不可恢复",
                    new String[]{"这个%s撤了吧", "%s不要了,取消掉"}),
    };

    private final List<ToolSpec> tools;
    private final Map<String, ToolSpec> byId;
    private final List<ToolSpec> core;

    private ToolCatalog(List<ToolSpec> tools) {
        this.tools = List.copyOf(tools);
        Map<String, ToolSpec> m = new LinkedHashMap<>();
        for (ToolSpec t : this.tools) {
            m.put(t.id(), t);
        }
        this.byId = Map.copyOf(m);
        this.core = buildCore();
    }

    /** 全局单例:目录是只读的,建一次就够。 */
    public static ToolCatalog standard() {
        return Holder.INSTANCE;
    }

    private static final class Holder {
        private static final ToolCatalog INSTANCE = new ToolCatalog(generate());
    }

    private static List<ToolSpec> generate() {
        List<ToolSpec> out = new ArrayList<>(240);
        for (Domain d : Domain.values()) {
            for (int i = 0; i < d.objectKeys().size(); i++) {
                String objKey = d.objectKeys().get(i);
                String objLabel = d.objectLabel(i);
                for (Verb v : VERBS) {
                    String desc = v.descFmt().formatted(objLabel) + "。" + d.hint();
                    int tokens = 32 + desc.length() + v.params() * 16 + 8;
                    out.add(new ToolSpec(
                            d.key() + "." + objKey + "." + v.key(),
                            v.label() + objLabel,
                            d.key(),
                            d.label(),
                            v.key(),
                            d.key() + "." + objKey,
                            objLabel,
                            desc,
                            v.params(),
                            tokens,
                            List.of(v.queryFmt()[0].formatted(objLabel), v.queryFmt()[1].formatted(objLabel))));
                }
            }
        }
        return out;
    }

    /**
     * 核心集:每个域挑一个"查询首个对象"的入口,共 12 个。
     *
     * <p>核心集的职责不是覆盖业务,而是<b>兜住模糊追问</b> —— "刚才那个怎么样了"
     * 这类 query 检索不出东西,但核心集里的查询工具至少让模型有事可做。
     */
    private List<ToolSpec> buildCore() {
        List<ToolSpec> out = new ArrayList<>(12);
        for (Domain d : Domain.values()) {
            String id = d.key() + "." + d.objectKeys().get(0) + ".query";
            out.add(require(id));
        }
        return List.copyOf(out);
    }

    public List<ToolSpec> tools() {
        return tools;
    }

    public List<ToolSpec> core() {
        return core;
    }

    public int size() {
        return tools.size();
    }

    public int totalTokens() {
        return tools.stream().mapToInt(ToolSpec::tokens).sum();
    }

    public Optional<ToolSpec> byId(String id) {
        return Optional.ofNullable(byId.get(id));
    }

    public ToolSpec require(String id) {
        return byId(id).orElseThrow(() -> new IllegalArgumentException("未知工具 " + id));
    }

    public List<ToolSpec> byDomain(String domainKey) {
        return tools.stream().filter(t -> t.domainKey().equals(domainKey)).toList();
    }
}
