package com.example.toolver.catalog;

/**
 * 工具块的四种排布。这是这篇文章唯一的"自变量",
 * 因为版本化能不能成立,全看版本号落在了工具块的哪个位置、以及冻结点是不是真的冻住了。
 *
 * <p><b>L0 VERSION_FIRST</b>:第一段就是 {@code v13}。看起来最自然 ——
 * "先声明版本再给工具" —— 但它把版本号放进了前缀的第一个字节。
 * 后果是:任何一次版本变化,整个工具块 + 系统提示词 + 全部历史一起作废。
 *
 * <p><b>L1 VERSION_TAIL</b>:版本号放工具块末尾。版本号变了,但前面的工具段
 * 还能命中。这是最小改动就能拿到大部分收益的做法。
 *
 * <p><b>L2 FROZEN_CONTRACT</b>:L1 加"冻结纪律" —— 12 个入口的描述与 schema
 * 在一个大版本周期内不许改,要改就加新工具、老工具走弃用流程。它们排在最前面,
 * 是所有会话共用的那 1,460 token。
 *
 * <p><b>L3 FROZEN_DEPRECATED_TAIL</b>:L2 加"弃用区" —— 要删的工具先挪到末尾
 * 并标 deprecated。删除从"在中间挖洞"变成"从尾部截一段"。
 */
public enum Layout {

    VERSION_FIRST("L0 版本号在最前", false, false),
    VERSION_TAIL("L1 版本号在尾", false, false),
    FROZEN_CONTRACT("L2 L1 + 冻结纪律", true, false),
    FROZEN_DEPRECATED_TAIL("L3 L2 + 弃用区尾部隔离", true, true);

    private final String label;
    private final boolean frozenContract;
    private final boolean deprecatedTail;

    Layout(String label, boolean frozenContract, boolean deprecatedTail) {
        this.label = label;
        this.frozenContract = frozenContract;
        this.deprecatedTail = deprecatedTail;
    }

    public String label() {
        return label;
    }

    /**
     * 冻结点是否受"不许改"的纪律保护。
     *
     * <p>这一条比"排在前面"重要得多:排在前面只是排版,不让人改才是工程。
     * 没有这条纪律,那 12 个工具照样会被顺手改一个描述,然后全体会话的
     * 1,460 token 前缀一起失效 —— 而这 1,460 token 是所有会话共用的,
     * 它一坏,坏的是"所有人"。
     */
    public boolean frozenContract() {
        return frozenContract;
    }

    /** 待删工具是否挪到尾部弃用区(而不是留在原位)。 */
    public boolean deprecatedTail() {
        return deprecatedTail;
    }

    public boolean versionAtFront() {
        return this == VERSION_FIRST;
    }
}
