package com.example.lifecycle.policy;

/** 会话被强制搬到新版本时,旧上下文怎么处理。 */
public enum MigrationMode {

    /**
     * 硬切:新版本上开一个空会话。工具子集、系统提示、历史全部重建。
     * 账单最便宜(少了历史),但任务上下文归零。
     */
    HARD("硬切"),

    /**
     * 检查点:让模型把旧会话压成一段 800 token 的摘要(多一次调用),
     * 在新版本上以"摘要 + 后续回合"的方式接着跑。
     */
    CHECKPOINT("检查点");

    private final String label;

    MigrationMode(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
