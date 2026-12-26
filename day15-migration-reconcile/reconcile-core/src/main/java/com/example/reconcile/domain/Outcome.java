package com.example.reconcile.domain;

/** 一次迁移事件里那笔在途调用的结局。 */
public enum Outcome {
    OK("正确"),
    DUPLICATE("重复"),
    WRONG_AMOUNT("金额错"),
    SILENT_LOSS("丢单"),
    WRONG_EFFECT("语义错"),
    STUCK("卡住"),
    MANUAL("人工");

    private final String label;

    Outcome(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public boolean bad() {
        return this != OK;
    }
}
