package com.example.toolrag.retrieve;

import com.example.toolrag.catalog.ToolSpec;

/** 一条检索结果:工具 + 分数。分数为 0 表示一个词都没命中。 */
public record Scored(ToolSpec tool, double score) implements Comparable<Scored> {

    @Override
    public int compareTo(Scored o) {
        int c = Double.compare(o.score, score);
        return c != 0 ? c : tool.id().compareTo(o.tool.id());
    }
}
