package com.example.close.domain;

/** 一次「关闭排空通道」的结局。 */
public enum Verdict {
    /** 关闭时,所有受理过的调用都已拿到终态凭据,此后再无未结清事件。 */
    SAFE("安全关闭"),
    /** 关闭时还有调用没结清,后来果然有事件落在已关闭的通道上。 */
    PREMATURE("误关"),
    /** 观察窗里始终等不到某个计数归零,30 天后通道仍不敢关。 */
    HUNG("超期挂死");

    private final String label;

    Verdict(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
