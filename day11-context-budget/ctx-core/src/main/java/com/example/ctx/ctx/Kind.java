package com.example.ctx.ctx;

/**
 * 上下文片段的种类。
 *
 * <p>种类本身就是优先级:这不是设计偷懒,而是因为<b>淘汰必须有一个稳定的排序依据</b>。
 * 如果让每个调用方自己传一个 0~100 的分数,三天之后没人说得清"为什么这条 61 那条 59"。
 *
 * <p>注意 {@link #TOOL_SCHEMA} 和 {@link #SYSTEM} 的 {@code stable} 标记 —— 它们是前缀缓存的
 * 全部本钱。凡是会变的东西(时间戳、会话 id、随机种子)都不许进这两个种类。
 */
public enum Kind {

    /** 系统提示词。稳定,可缓存,最贵的一行字。 */
    SYSTEM(100, true),

    /** 用户这一轮的问题。永不淘汰。 */
    QUESTION(96, false),

    /** 工具 JSON Schema。稳定,可缓存,通常比系统提示词还大。 */
    TOOL_SCHEMA(92, true),

    /** 记忆摘要。跨会话的长期结论,可以压缩但别丢。 */
    MEMORY(74, false),

    /** 被淘汰片段压成的一条摘要。属于"降级保留"。 */
    SUMMARY(66, false),

    /** 检索召回的业务片段。最容易超配,也最容易被误删。 */
    RETRIEVAL(60, false),

    /** 历史对话轮次。越旧越不值钱 —— 这条衰减规则由装配器负责。 */
    TURN(40, false),

    /** 工具原始返回。占地方,通常用完即弃。 */
    SCRATCH(28, false);

    private final int basePriority;
    private final boolean stable;

    Kind(int basePriority, boolean stable) {
        this.basePriority = basePriority;
        this.stable = stable;
    }

    public int basePriority() {
        return basePriority;
    }

    public boolean stable() {
        return stable;
    }
}
