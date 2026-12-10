package com.example.idem.ledger;

/** 唯一索引拒绝了一次重复记账。这不是异常,是防线生效的信号。 */
public class DuplicateEntry extends RuntimeException {

    private final String orderId;
    private final String entry;

    public DuplicateEntry(String orderId, String entry) {
        super("账本已有 " + orderId + "/" + entry);
        this.orderId = orderId;
        this.entry = entry;
    }

    public String orderId() {
        return orderId;
    }

    public String entry() {
        return entry;
    }
}
