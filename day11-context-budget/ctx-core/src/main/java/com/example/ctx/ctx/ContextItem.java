package com.example.ctx.ctx;

/**
 * 一个上下文片段。
 *
 * <p>{@code tokens} 是显式给的,不是数出来的 —— 这样这个工程不依赖具体 tokenizer,
 * 也方便把"GPT 的 4 字符/token"和"中文的 1.5 字/token"这些差异挡在装配器外面。
 * 生产里这个字段来自 tokenizer,测试里来自标注。
 *
 * @param id     片段 id。检索片段的 id 会被任务用来做"证据是否还在"的核对
 * @param kind   种类,决定基础优先级与是否可缓存
 * @param text   正文(演示用,装配器只关心 tokens)
 * @param tokens token 数
 * @param age    距离当前轮数的"新近度",0 = 最新
 */
public record ContextItem(String id, Kind kind, String text, int tokens, int age) {

    public ContextItem {
        if (tokens < 0) {
            throw new IllegalArgumentException("tokens 不能为负: " + tokens);
        }
    }

    public static ContextItem of(String id, Kind kind, String text, int tokens) {
        return new ContextItem(id, kind, text, tokens, 0);
    }

    /**
     * 有效优先级 = 种类基础分 + 新近度加成。
     *
     * <p>历史轮次的加成上限是 18 分,刚好够一个"三轮以内"的话压过一个检索片段,
     * 但压不过记忆摘要。这个上限不是拍出来的:它对应"用户刚才说的"和"知识库里查到的"
     * 到底哪个更该留 —— 短对话里前者更值钱,长对话里后者更值钱,中间有个交叉点。
     */
    public int score() {
        int base = kind.basePriority();
        if (kind == Kind.TURN) {
            base += Math.max(0, 18 - age * 2);
        } else if (kind == Kind.RETRIEVAL) {
            base += Math.max(0, 6 - age);
        }
        return base;
    }

    public int cost() {
        return tokens;
    }
}
