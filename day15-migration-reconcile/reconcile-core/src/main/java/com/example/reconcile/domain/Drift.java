package com.example.reconcile.domain;

/**
 * v1 到 v2 之间工具契约怎么变了。
 *
 * <p>前四种能被 schema 指纹(名字、参数、类型、单位)的 diff 抓到;最后一种
 * {@link #SEMANTICS} 同名同参、schema 一字不差,只有语义翻了 —— 指纹看不出来。
 */
public enum Drift {
    NONE("无漂移"),
    UNIT("单位变更"),
    REQUIRED_PARAM("新增必填参数"),
    RENAMED("工具改名"),
    REMOVED("工具下线"),
    SEMANTICS("同名同参·语义翻转");

    private final String label;

    Drift(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
