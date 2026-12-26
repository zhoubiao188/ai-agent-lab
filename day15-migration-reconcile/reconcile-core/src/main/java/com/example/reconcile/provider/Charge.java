package com.example.reconcile.provider;

/** 支付通道账本里的一笔扣款。 */
public record Charge(String chargeId, String orderId, long amountCents, String idemKey, String channel) {
}
