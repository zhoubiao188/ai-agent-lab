package com.example.toolrag.llm;

import java.util.List;

/**
 * 一轮对话:用户说了什么、这一轮<b>必须</b>用到哪几个工具。
 *
 * <p>required 是评测的锚点。真实环境里它来自人工标注或线上日志回放,
 * 这里由语料生成器保证自洽:query 是从工具的口语触发句改出来的,
 * 所以"必须用这个工具"这件事本身没有歧义,歧义全在检索和选择上。
 */
public record Turn(int index, String query, List<String> required, boolean vague) {

    public int tokens() {
        return query.length() + 8;
    }
}
