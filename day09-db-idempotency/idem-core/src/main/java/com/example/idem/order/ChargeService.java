package com.example.idem.order;

import com.example.idem.db.Db;
import com.example.idem.db.Tx;
import com.example.idem.ledger.DuplicateEntry;
import com.example.idem.ledger.LedgerRepository;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 支付服务:把订单推到 PAID,同时在账本记一笔 CHARGE。
 *
 * <p>整个动作在**一个事务**里:改状态和记账要么都成,要么都不成。
 * 这是本篇唯一不能妥协的地方 —— 幂等记录可以糙,这一步不行。
 */
public final class ChargeService {

    private final Db db;
    private final long businessDelayMillis;
    private final OrderRepository orders = new OrderRepository();
    private final LedgerRepository ledger = new LedgerRepository();

    public ChargeService(Db db) {
        this(db, 0);
    }

    /**
     * @param businessDelayMillis 模拟真实业务耗时(调支付网关、写下游)。
     *                            评测里给 3ms,是为了让 12 个并发请求都能在对方提交前读到旧状态 ——
     *                            这不是作弊,是把"同时到达"这件事真的做出来。
     */
    public ChargeService(Db db, long businessDelayMillis) {
        this.db = db;
        this.businessDelayMillis = businessDelayMillis;
    }

    /**
     * @param stateMachine true 走条件更新(CAS);false 走无条件覆盖(对照组)
     */
    public WorkResult charge(String orderId, boolean stateMachine) {
        return Tx.write(db, c -> {
            Order order = orders.find(c, orderId);
            if (order == null) {
                throw new BusinessException(404, "订单不存在");
            }

            if (order.status().alreadyAtOrBeyond(OrderStatus.PAID)) {
                return WorkResult.of(body(orderId, order.amount(), "ALREADY_PAID"), false);
            }

            pause();

            if (stateMachine) {
                if (!order.status().canGoTo(OrderStatus.PAID)) {
                    throw new BusinessException(409, "状态 " + order.status() + " 不能支付");
                }
                if (!orders.advance(c, orderId, order.status(), OrderStatus.PAID)) {
                    // 有另一个线程在我们判断之后抢先跃迁了。
                    // 不是错误,是并发 —— 但**不是我做的**,所以 applied=false。
                    return WorkResult.of(body(orderId, order.amount(), "RACED_ALREADY_PAID"),
                            false);
                }
            } else {
                orders.overwrite(c, orderId, OrderStatus.PAID);
            }

            try {
                ledger.append(c, orderId, "CHARGE", order.amount());
            } catch (DuplicateEntry e) {
                // 关键的一行:这里的 applied 和上面的 RACED 一样都是"我没记成账",
                // 但这一支是**事后**才知道的。异常抛出来的那一刻,状态更新已经写进事务了,
                // 你手上没有"我到底改了几行"这个数字,只能返回 200,然后以为是自己干的。
                return WorkResult.of(body(orderId, order.amount(), "LEDGER_DUPLICATE_BLOCKED"),
                        true);
            }
            return WorkResult.of(body(orderId, order.amount(), "CHARGED"), true);
        });
    }

    private void pause() {
        if (businessDelayMillis <= 0) {
            return;
        }
        try {
            Thread.sleep(businessDelayMillis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private Map<String, Object> body(String orderId, BigDecimal amount, String result) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("orderId", orderId);
        m.put("status", "PAID");
        m.put("amount", amount);
        m.put("result", result);
        return m;
    }

    public OrderRepository orders() {
        return orders;
    }

    public LedgerRepository ledger() {
        return ledger;
    }
}
