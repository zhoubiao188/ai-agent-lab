package com.example.idem.idem;

import com.example.idem.db.Db;
import com.example.idem.db.DbException;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;

/**
 * 把幂等键交给数据库:插入成功即抢到,插入冲突即别人先到了。
 *
 * <p>关键在一件事:**抢占动作是一条 INSERT,不是"查一下再决定"**。
 * INSERT 的原子性由主键索引提供,那是数据库的强项;
 * "查一下再决定"的原子性由你的代码提供,而你的代码在锁外面。
 *
 * <p>抢占和业务**不在同一个事务**里。这是有意的:
 * 业务可能跑几百毫秒,把它和幂等记录绑在一个长事务里,等于一行记录锁住整条链路。
 * 代价是可能留下一条 IN_PROGRESS —— 可以接受,因为后面还有状态机和账本两道硬防线,
 * 而且 IN_PROGRESS 超时后可以被回收。
 */
public final class JdbcIdemStore implements IdemStore {

    private final Db db;
    private final boolean persistResult;

    public JdbcIdemStore(Db db, boolean persistResult) {
        this.db = db;
        this.persistResult = persistResult;
    }

    @Override
    public boolean persistResult() {
        return persistResult;
    }

    @Override
    public Claim tryClaim(String key, String requestHash) {
        for (int attempt = 0; attempt < 3; attempt++) {
            try {
                insertInProgress(key, requestHash);
                return new Claim.Granted(key);
            } catch (SQLException e) {
                if (!isUniqueViolation(e)) {
                    throw new DbException("写幂等记录失败 " + key, e);
                }
            }

            IdemRecord record = load(key);
            if (record == null) {
                // 极少数情况:冲突之后对方回滚了,记录已经不在。重新抢一次。
                continue;
            }
            return Claims.classify(record, requestHash, persistResult);
        }
        throw new DbException("幂等键反复抢占失败 " + key);
    }

    @Override
    public void complete(String key, int code, String body) {
        finish(key, IdemState.COMPLETED, code, body);
    }

    @Override
    public void fail(String key, int code, String body) {
        finish(key, IdemState.FAILED, code, body);
    }

    @Override
    public void release(String key) {
        try (Connection c = db.open();
             PreparedStatement ps = c.prepareStatement(
                     "DELETE FROM idem_record WHERE idem_key=?")) {
            ps.setString(1, key);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new DbException("释放幂等键失败 " + key, e);
        }
    }

    @Override
    public IdemRecord peek(String key) {
        return load(key);
    }

    private void insertInProgress(String key, String requestHash) throws SQLException {
        try (Connection c = db.open();
             PreparedStatement ps = c.prepareStatement(
                     "INSERT INTO idem_record(idem_key, request_hash, state, created_at, updated_at) "
                             + "VALUES (?,?,?,?,?)")) {
            Timestamp now = new Timestamp(System.currentTimeMillis());
            ps.setString(1, key);
            ps.setString(2, requestHash);
            ps.setString(3, IdemState.IN_PROGRESS.name());
            ps.setTimestamp(4, now);
            ps.setTimestamp(5, now);
            ps.executeUpdate();
        }
    }

    private void finish(String key, IdemState state, int code, String body) {
        try (Connection c = db.open();
             PreparedStatement ps = c.prepareStatement(
                     "UPDATE idem_record SET state=?, response_code=?, response_body=?, updated_at=? "
                             + "WHERE idem_key=?")) {
            ps.setString(1, state.name());
            ps.setInt(2, code);
            ps.setString(3, body);
            ps.setTimestamp(4, new Timestamp(System.currentTimeMillis()));
            ps.setString(5, key);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new DbException("更新幂等记录失败 " + key, e);
        }
    }

    private IdemRecord load(String key) {
        try (Connection c = db.open();
             PreparedStatement ps = c.prepareStatement(
                     "SELECT idem_key, request_hash, state, response_code, response_body, updated_at "
                             + "FROM idem_record WHERE idem_key=?")) {
            ps.setString(1, key);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                return new IdemRecord(
                        rs.getString("idem_key"),
                        rs.getString("request_hash"),
                        IdemState.valueOf(rs.getString("state")),
                        rs.getInt("response_code"),
                        rs.getString("response_body"),
                        rs.getTimestamp("updated_at").getTime());
            }
        } catch (SQLException e) {
            throw new DbException("读幂等记录失败 " + key, e);
        }
    }

    private static boolean isUniqueViolation(SQLException e) {
        return "23505".equals(e.getSQLState()) || e.getErrorCode() == 23505
                || e.getErrorCode() == 1062;
    }
}
