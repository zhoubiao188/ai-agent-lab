package com.example.close.domain;

/**
 * 六档「排空判空」口径。每一档只比上一档多看一眼东西。
 *
 * <p>关闭排空通道的前提是「真的空了」。问题在于「空」是对哪本账说的:
 * 队列?租约表?等回调表?对账未决表?还是覆盖账本里每一笔的终态凭据?
 */
public enum Rule {
    G0_QUEUE("G0", "队列判空", "只认 queue.size() == 0",
            "在途租约、等回调、待对账、账外"),
    G1_LEASE("G1", "队列 + 在途租约", "排队为空,且没有一份有效租约",
            "租约已过期的僵尸、等回调、待对账、账外"),
    G2_CALLBACK("G2", "再等回调归零", "再加「等回调」计数归零(不设上限)",
            "僵尸、待对账、账外;回调永久丢失就永远关不掉"),
    G3_RECONCILE("G3", "再对账重查两次", "未决单向通道查两次(封口后 +1h、+7h),查无此单就判失败",
            "两次查询之后才落地的僵尸、待对账与账外"),
    G4_LEDGER("G4", "逐笔销账", "覆盖账本里每一笔都拿终态凭据:在途等它结束,无凭据的同键重放",
            "不在账本里的账外调用"),
    G5_INTENT("G5", "写前意图 + 逐笔销账 + 24h 静默窗", "先写意图再发调用(账外不可能存在),全部结清后再静默 24h",
            "无");

    private final String code;
    private final String label;
    private final String adds;
    private final String misses;

    Rule(String code, String label, String adds, String misses) {
        this.code = code;
        this.label = label;
        this.adds = adds;
        this.misses = misses;
    }

    public String code() {
        return code;
    }

    public String label() {
        return label;
    }

    public String adds() {
        return adds;
    }

    public String misses() {
        return misses;
    }
}
