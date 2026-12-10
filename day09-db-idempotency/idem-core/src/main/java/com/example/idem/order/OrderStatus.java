package com.example.idem.order;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * 订单状态。它不只是个字段,它是一张**允许跃迁的表**。
 *
 * <p>状态机的价值不在"有几个状态",而在"哪条边不存在"。
 * 没有这张表,`UPDATE orders SET status='PAID'` 能把一个已取消的订单改成已支付,
 * 数据库不会拦你 —— 它会很乐意地把这行改掉。
 */
public enum OrderStatus {

    CREATED, PAID, SHIPPED, REFUNDING, REFUNDED, CANCELLED;

    private static final Map<OrderStatus, Set<OrderStatus>> ALLOWED = new EnumMap<>(OrderStatus.class);

    static {
        ALLOWED.put(CREATED, EnumSet.of(PAID, CANCELLED));
        ALLOWED.put(PAID, EnumSet.of(SHIPPED, REFUNDING));
        ALLOWED.put(SHIPPED, EnumSet.of(REFUNDING));
        ALLOWED.put(REFUNDING, EnumSet.of(REFUNDED, PAID));
        ALLOWED.put(REFUNDED, EnumSet.noneOf(OrderStatus.class));
        ALLOWED.put(CANCELLED, EnumSet.noneOf(OrderStatus.class));
    }

    public boolean canGoTo(OrderStatus next) {
        return ALLOWED.getOrDefault(this, Set.of()).contains(next);
    }

    /**
     * 是否已经到达或越过了目标状态。
     *
     * <p>用来区分「重复请求」和「非法请求」:PAID 再请求一次 PAID 是重复,应返回成功;
     * CREATED 直接请求 REFUNDED 是跳步,必须报错。
     * 两者在 SQL 里都是 `WHERE status=?` affected=0,不区分就把 bug 当成了幂等。
     */
    public boolean alreadyAtOrBeyond(OrderStatus target) {
        if (this == target) {
            return true;
        }
        return switch (target) {
            case PAID -> this == SHIPPED || this == REFUNDING || this == REFUNDED;
            case SHIPPED -> this == REFUNDING || this == REFUNDED;
            case REFUNDING -> this == REFUNDED;
            default -> false;
        };
    }
}
