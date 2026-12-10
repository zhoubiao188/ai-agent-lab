package com.example.idem.order;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;

/**
 * 订单仓储。写状态只有一个入口:**条件更新**。
 *
 * <p>没有 setStatus(id, status)。这是刻意的 —— 一旦提供无条件 setter,
 * 就一定有人会在某个分支里调用它,状态机随即形同虚设。
 * 收敛到 advance(from, to),所有跃迁都必须说出"从哪来"。
 */
public final class OrderRepository {

    public void create(Connection c, String id, BigDecimal amount) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO orders(id, status, amount, version, updated_at) VALUES (?,?,?,0,?)")) {
            ps.setString(1, id);
            ps.setString(2, OrderStatus.CREATED.name());
            ps.setBigDecimal(3, amount);
            ps.setTimestamp(4, new Timestamp(System.currentTimeMillis()));
            ps.executeUpdate();
        }
    }

    public Order find(Connection c, String id) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT id, status, amount, version FROM orders WHERE id=?")) {
            ps.setString(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                return new Order(rs.getString("id"),
                        OrderStatus.valueOf(rs.getString("status")),
                        rs.getBigDecimal("amount"),
                        rs.getInt("version"));
            }
        }
    }

    /**
     * 状态机 CAS:只有当前状态正好是 from 时才改成 to,返回是否改成功。
     *
     * <p>返回 false 有两种含义,调用方必须自己区分:
     * "已经改过了"(重复请求,应返回成功)和"根本不该改"(跳步,应报错)。
     * 数据库只告诉你 affected=0,区分靠 alreadyAtOrBeyond。
     *
     * <p>为什么用 affected rows 而不是「先 SELECT 再判断再 UPDATE」:
     * 两个线程可以同时读到 CREATED,然后同时写 PAID。行锁只在写的时候加,
     * 判断发生在锁之外。把判断写进 WHERE,判断和写就在同一把锁里。
     */
    public boolean advance(Connection c, String id, OrderStatus from, OrderStatus to)
            throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "UPDATE orders SET status=?, version=version+1, updated_at=? "
                        + "WHERE id=? AND status=?")) {
            ps.setString(1, to.name());
            ps.setTimestamp(2, new Timestamp(System.currentTimeMillis()));
            ps.setString(3, id);
            ps.setString(4, from.name());
            return ps.executeUpdate() == 1;
        }
    }

    /** 反面教材:无条件写状态。评测里的 A0 配置走这条路,它永远"成功"。 */
    public void overwrite(Connection c, String id, OrderStatus to) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "UPDATE orders SET status=?, version=version+1, updated_at=? WHERE id=?")) {
            ps.setString(1, to.name());
            ps.setTimestamp(2, new Timestamp(System.currentTimeMillis()));
            ps.setString(3, id);
            ps.executeUpdate();
        }
    }

    public long countByStatus(Connection c, OrderStatus status) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT COUNT(*) FROM orders WHERE status=?")) {
            ps.setString(1, status.name());
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getLong(1);
            }
        }
    }
}
