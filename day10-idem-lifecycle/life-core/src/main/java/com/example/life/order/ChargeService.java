package com.example.life.order;

import com.example.life.db.Db;
import com.example.life.db.DbException;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 扣款业务。顺序是刻意的:**先算清楚这单还能不能扣,再让网关出钱,最后改订单状态**。
 *
 * <p>把顺序倒过来(先改状态再扣钱),中间挂掉就是「订单已支付、钱没出去」;
 * 先扣钱再改状态,中间挂掉是「钱出去了、订单没改」—— 后者更糟,但可对账。
 * 这两种中间态 Day08 已经算过账,这里只做最省事的那条:扣钱需要状态还不是 PAID。
 *
 * <p>注意这里**没有任何幂等键的逻辑**。这是本项目的分层原则:
 * 业务层只管"这单该不该扣、扣了几笔",键的生死归存储层。
 * 一旦业务层开始判断"这个键是不是过期了",你就有两套真相了。
 */
public final class ChargeService {

    private final Db db;
    private final PaymentGateway gateway;

    /**
     * 故障注入。真实系统里,"扣款成功、改单失败"是重复支付最主要的来源:
     * 进程在两步之间被杀,订单还是 CREATED,而钱已经出去了。
     * 没有这个注入,任何评测都会得出"状态机已经够用了"的错误结论。
     */
    private java.util.function.Predicate<String> crashPlan = o -> false;

    public ChargeService(Db db, PaymentGateway gateway) {
        this.db = db;
        this.gateway = gateway;
    }

    public void crashPlan(java.util.function.Predicate<String> plan) {
        this.crashPlan = plan;
    }

    public WorkResult charge(String orderId, String sku, BigDecimal amount, long nowMillis) {
        String status = statusOf(orderId);
        if (status == null) {
            throw new BusinessException(404, "订单不存在: " + orderId);
        }
        if (!"CREATED".equals(status)) {
            // 已经付过了。这里返回 alreadyDone,而不是抛异常:
            // 重放要求"同样的响应",抛异常会把一个成功的结果变成一个错误码。
            // 注意:这里只**读**已有 chargeId,绝不能再调一次网关。
            // 调了就是"为了拿一个 id,顺手又扣了一笔" —— 这个 bug 在真实代码里非常常见,
            // 而且只在没有唯一约束的环境里才暴露。
            return WorkResult.alreadyDone(body(orderId, sku, amount, "PAID",
                    gateway.existingChargeId(orderId)));
        }
        if (amount.signum() <= 0) {
            throw new BusinessException(400, "金额必须大于 0");
        }

        PaymentGateway.Charge charge = gateway.charge(orderId, amount, nowMillis);
        if (!charge.applied()) {
            // 账本唯一索引已经有过这一笔(可能是上一次执行到一半的产物)。
            // 这时不能再改状态机之外的东西,按 alreadyDone 处理。
            return WorkResult.alreadyDone(body(orderId, sku, amount, "PAID", charge.chargeId()));
        }

        if (crashPlan.test(orderId)) {
            // 钱已经出去了,订单还是 CREATED。这个中间态会一直留在这里,
            // 直到有人重试、对账或者人工介入。
            throw new IllegalStateException("进程在改单前挂掉:中间态");
        }

        int updated = markPaid(orderId, nowMillis);
        if (updated == 0) {
            // 状态被别的请求改了。钱已经出去,这里只补状态,不算新发生的事。
            return WorkResult.alreadyDone(body(orderId, sku, amount, "PAID", charge.chargeId()));
        }
        return WorkResult.applied(body(orderId, sku, amount, "PAID", charge.chargeId()));
    }

    public void createOrder(String orderId, String sku, BigDecimal amount, long nowMillis) {
        try (Connection c = db.open();
             PreparedStatement ps = c.prepareStatement("""
                     INSERT INTO orders(id, sku, status, amount, updated_at)
                     VALUES (?,?,'CREATED',?,?)
                     """)) {
            ps.setString(1, orderId);
            ps.setString(2, sku);
            ps.setBigDecimal(3, amount);
            ps.setTimestamp(4, new Timestamp(nowMillis));
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new DbException("建单失败 " + orderId, e);
        }
    }

    public String statusOf(String orderId) {
        try (Connection c = db.open();
             PreparedStatement ps = c.prepareStatement("SELECT status FROM orders WHERE id=?")) {
            ps.setString(1, orderId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString(1) : null;
            }
        } catch (SQLException e) {
            throw new DbException("查单失败 " + orderId, e);
        }
    }

    private int markPaid(String orderId, long nowMillis) {
        try (Connection c = db.open();
             PreparedStatement ps = c.prepareStatement("""
                     UPDATE orders SET status='PAID', updated_at=?
                     WHERE id=? AND status='CREATED'
                     """)) {
            ps.setTimestamp(1, new Timestamp(nowMillis));
            ps.setString(2, orderId);
            return ps.executeUpdate();
        } catch (SQLException e) {
            throw new DbException("改单失败 " + orderId, e);
        }
    }

    private Map<String, Object> body(String orderId, String sku, BigDecimal amount,
                                     String status, String chargeId) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("orderId", orderId);
        body.put("sku", sku);
        body.put("amount", amount);
        body.put("status", status);
        body.put("chargeId", chargeId);
        return body;
    }
}
