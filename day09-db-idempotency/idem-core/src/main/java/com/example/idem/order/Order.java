package com.example.idem.order;

import java.math.BigDecimal;

/** 订单快照。version 是乐观锁的版本号,真正生效的是 UPDATE 的 WHERE 条件。 */
public record Order(String id, OrderStatus status, BigDecimal amount, int version) {
}
