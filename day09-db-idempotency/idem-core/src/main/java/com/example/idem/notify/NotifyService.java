package com.example.idem.notify;

import com.example.idem.db.Db;
import com.example.idem.db.DbException;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 发通知。它代表所有"数据库约束管不到"的副作用。
 *
 * <p>这里没有唯一索引可用 —— 一条"支付成功"的通知和另一条长得一模一样,
 * 数据库凭什么判断哪条是重复的?判断不了。所以这类副作用的防重,
 * 只能靠**决定要不要调用它**的那一层做对。
 */
public final class NotifyService {

    private final Db db;
    private final AtomicInteger sent = new AtomicInteger();

    public NotifyService(Db db) {
        this.db = db;
    }

    public void paymentSucceeded(String orderId) {
        try (Connection c = db.open();
             PreparedStatement ps = c.prepareStatement(
                     "INSERT INTO notify_log(order_id, content, created_at) VALUES (?,?,?)")) {
            ps.setString(1, orderId);
            ps.setString(2, "您的订单已支付");
            ps.setTimestamp(3, new Timestamp(System.currentTimeMillis()));
            ps.executeUpdate();
            sent.incrementAndGet();
        } catch (SQLException e) {
            throw new DbException("发通知失败 " + orderId, e);
        }
    }

    public long count(String orderId) {
        try (Connection c = db.open();
             PreparedStatement ps = c.prepareStatement(
                     "SELECT COUNT(*) FROM notify_log WHERE order_id=?")) {
            ps.setString(1, orderId);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getLong(1);
            }
        } catch (SQLException e) {
            throw new DbException("统计通知失败", e);
        }
    }

    public long total() {
        try (Connection c = db.open();
             PreparedStatement ps = c.prepareStatement("SELECT COUNT(*) FROM notify_log");
             ResultSet rs = ps.executeQuery()) {
            rs.next();
            return rs.getLong(1);
        } catch (SQLException e) {
            throw new DbException("统计通知失败", e);
        }
    }

    public int sentInProcess() {
        return sent.get();
    }
}
