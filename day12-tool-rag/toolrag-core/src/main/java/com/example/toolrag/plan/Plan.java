package com.example.toolrag.plan;

import com.example.toolrag.catalog.ToolSpec;

import java.util.List;

/**
 * 一次规划的结果。
 *
 * <p>{@code changed} 是这篇文章的"电表":工具集每变一次,前缀缓存就从头再读一遍。
 * 省钱不是靠"少放工具",是靠"少变工具"。
 */
public record Plan(List<ToolSpec> tools, boolean changed, double bestScore, int retrieved) {

    public List<String> ids() {
        return tools.stream().map(ToolSpec::id).toList();
    }

    public int tokens() {
        return tools.stream().mapToInt(ToolSpec::tokens).sum();
    }

    public boolean contains(String id) {
        return tools.stream().anyMatch(t -> t.id().equals(id));
    }
}
