package com.example.life.notify;

import com.example.life.db.Db;
import com.example.life.db.DbException;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Timestamp;

/**
 * 通知。短信、推送、加积分、发券、往消息队列丢一条 —— 所有**落在数据库约束之外、
 * 却会真花钱**的副作用都在这一类。
 *
 * <p>它没有唯一索引可加,所以它对幂等键的依赖是全文里最重的一处:
 * 键一过期,重复扣款还能被账本拦住,重复发短信谁也拦不住。
 */
public final class NotifyService {

    private final Db db;

    public NotifyService(Db db) {
        this.db = db;
    }

    public void paymentSucceeded(String orderId, long nowMillis) {
        try (Connection c = db.open();
             PreparedStatement ps = c.prepareStatement("""
                     INSERT INTO notify_log(order_id, content, created_at)
                     VALUES (?,?,?)
                     """)) {
            ps.setString(1, orderId);
            ps.setString(2, "支付成功通知");
            ps.setTimestamp(3, new Timestamp(nowMillis));
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new DbException("发通知失败 " + orderId, e);
        }
    }

    public long countFor(String orderId) {
        try (Connection c = db.open();
             PreparedStatement ps = c.prepareStatement(
                     "SELECT COUNT(*) FROM notify_log WHERE order_id=?")) {
            ps.setString(1, orderId);
            try (var rs = ps.executeQuery()) {
                rs.next();
                return rs.getLong(1);
            }
        } catch (SQLException e) {
            throw new DbException("统计通知失败 " + orderId, e);
        }
    }
}
