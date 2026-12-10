package com.example.idem.ledger;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;

/**
 * 账本。钱只能记一次,这条规则由唯一索引 (order_id, entry) 保证。
 *
 * <p>代码里没有任何判重逻辑,insert 完事。重复了数据库自己会拒绝 ——
 * 这是全篇最省事也最可靠的一层,因为它不需要你记得去做。
 */
public final class LedgerRepository {

    /** @throws DuplicateEntry 同一条流水已存在,说明这笔钱记过了 */
    public void append(Connection c, String orderId, String entry, BigDecimal amount)
            throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO ledger(order_id, entry, amount, created_at) VALUES (?,?,?,?)")) {
            ps.setString(1, orderId);
            ps.setString(2, entry);
            ps.setBigDecimal(3, amount);
            ps.setTimestamp(4, new Timestamp(System.currentTimeMillis()));
            ps.executeUpdate();
        } catch (SQLException e) {
            if (isUniqueViolation(e)) {
                throw new DuplicateEntry(orderId, entry);
            }
            throw e;
        }
    }

    public int count(Connection c, String orderId, String entry) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT COUNT(*) FROM ledger WHERE order_id=? AND entry=?")) {
            ps.setString(1, orderId);
            ps.setString(2, entry);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    public long total(Connection c) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT COUNT(*) FROM ledger");
             ResultSet rs = ps.executeQuery()) {
            rs.next();
            return rs.getLong(1);
        }
    }

    /** H2 / PostgreSQL 的唯一约束冲突是 23505,MySQL 是 1062。 */
    public static boolean isUniqueViolation(SQLException e) {
        return "23505".equals(e.getSQLState()) || e.getErrorCode() == 23505
                || e.getErrorCode() == 1062;
    }
}
