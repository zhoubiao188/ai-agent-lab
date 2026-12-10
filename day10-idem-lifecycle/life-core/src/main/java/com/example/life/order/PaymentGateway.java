package com.example.life.order;

import com.example.life.db.Db;
import com.example.life.db.DbException;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;

/**
 * 支付网关。这里模拟的是**钱真正出去**的那一步。
 *
 * <p>为什么它必须是一张表、而不是一个 boolean?因为"扣款成功"是这个世界里
 * 唯一不可撤销的事实。账本上有两行,就是两笔钱。幂等键活着的时候,第二行不会出现;
 * 键死了以后,唯一能拦住第二行的,只有 `(order_id, entry)` 唯一索引。
 *
 * <p>真实网关(支付宝、微信、Stripe)都有"商户订单号唯一"这个开关。
 * 很多事故的根因不是网关不支持,而是**根本没打开**。这里的
 * {@code ledgerConstraint} 就是这个开关。
 */
public final class PaymentGateway {

    private final Db db;
    private final boolean ledgerConstraint;

    public PaymentGateway(Db db, boolean ledgerConstraint) {
        this.db = db;
        this.ledgerConstraint = ledgerConstraint;
    }

    /**
     * @return applied=true 表示这次真的在账本上多了一笔钱;
     *         applied=false 表示账本上本来就有,网关把原来的 chargeId 还给你。
     */
    public Charge charge(String orderId, BigDecimal amount, long nowMillis) {
        try (Connection c = db.open()) {
            try (PreparedStatement ps = c.prepareStatement("""
                    INSERT INTO ledger(order_id, entry, amount, created_at)
                    VALUES (?, 'CHARGE', ?, ?)
                    """)) {
                ps.setString(1, orderId);
                ps.setBigDecimal(2, amount);
                ps.setTimestamp(3, new Timestamp(nowMillis));
                ps.executeUpdate();
                return new Charge("ch_" + orderId + "_" + nowMillis, true);
            } catch (SQLException e) {
                if (!ledgerConstraint || !isUniqueViolation(e)) {
                    throw new DbException("记账失败 " + orderId, e);
                }
                // 唯一索引挡住了第二笔钱。把原来那笔的 chargeId 查出来还回去。
                return new Charge(existingChargeId(c, orderId), false);
            }
        } catch (SQLException e) {
            throw new DbException("网关调用失败 " + orderId, e);
        }
    }

    /** 只读:把已经存在的 chargeId 查出来。绝不在这里补一笔。 */
    public String existingChargeId(String orderId) {
        try (Connection c = db.open()) {
            return existingChargeId(c, orderId);
        } catch (SQLException e) {
            throw new DbException("查 chargeId 失败 " + orderId, e);
        }
    }

    private String existingChargeId(Connection c, String orderId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT id FROM ledger WHERE order_id=? AND entry='CHARGE'")) {
            ps.setString(1, orderId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return "ch_" + orderId + "_" + rs.getLong(1);
                }
            }
        }
        return "ch_dup_" + orderId;
    }

    /** 账本上这一单实际扣了多少。评测"答错金额"必须看账本,不能看响应体。 */
    public java.math.BigDecimal chargedAmount(String orderId) {
        try (Connection c = db.open();
             PreparedStatement ps = c.prepareStatement(
                     "SELECT amount FROM ledger WHERE order_id=? AND entry='CHARGE' ORDER BY id")) {
            ps.setString(1, orderId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getBigDecimal(1) : null;
            }
        } catch (SQLException e) {
            throw new DbException("查账本金额失败 " + orderId, e);
        }
    }

    public long chargeRows(String orderId) {
        try (Connection c = db.open();
             PreparedStatement ps = c.prepareStatement(
                     "SELECT COUNT(*) FROM ledger WHERE order_id=? AND entry='CHARGE'")) {
            ps.setString(1, orderId);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getLong(1);
            }
        } catch (SQLException e) {
            throw new DbException("统计账本失败 " + orderId, e);
        }
    }

    private static boolean isUniqueViolation(SQLException e) {
        return "23505".equals(e.getSQLState()) || e.getErrorCode() == 23505
                || e.getErrorCode() == 1062;
    }

    public record Charge(String chargeId, boolean applied) {
    }
}
