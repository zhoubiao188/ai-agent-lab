package com.example.reconcile.handoff;

/**
 * 交班单里的一条在途操作。
 *
 * <p>{@code originalKey} 是 v1 发起时用的幂等键 —— 它是跨版本对账唯一的锚点;
 * {@code contractFp} 是发起时的工具契约指纹,到岸后与当前版本比对,决定是
 * 原样重放、走适配器,还是交给旧契约的排空通道。
 */
public record PendingOp(
        String opId,
        String tool,
        String orderId,
        long amountCents,
        String originalKey,
        String state,
        String contractFp) {
}
