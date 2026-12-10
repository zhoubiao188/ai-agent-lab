package com.example.life.life;

import com.example.life.db.Db;
import com.example.life.db.DbException;
import com.example.life.retention.RetentionPolicy;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;

/**
 * 幂等存储的 JDBC 实现。全篇最值得看的一段代码在 {@link #sweep(long)}:
 *
 * <p>热记录到期时,`HARD_DELETE` 直接消失;`ARCHIVE` 先把它压缩成一条冷记录再删。
 * **两行 SQL 的差别,就是"重试会不会重复扣款"的差别。**
 *
 * <p>另一个刻意的设计:抢占与归档查询在**同一个方法**里完成。
 * 因为"热表没有"和"冷表有"这件事,调用方不应该知道;
 * 一旦让调用方自己去查冷表,十个地方会有八个忘记查。
 */
public final class JdbcIdemStore implements IdemStore {

    /** IN_PROGRESS 超过这个年龄就认为执行者已经死了。生产里要大于最长业务耗时。 */
    private static final long INFLIGHT_TIMEOUT = 60_000L;

    private final Db db;
    private final RetentionPolicy policy;

    public JdbcIdemStore(Db db, RetentionPolicy policy) {
        this.db = db;
        this.policy = policy;
    }

    @Override
    public Claim tryClaim(String key, String requestHash, long nowMillis) {
        // 顺序很关键:热表 → 冷表 → 才抢。
        // 如果像"为了快"那样先 INSERT 再说,冷表里的墓碑会被一条新热记录盖过去,
        // 于是归档完全失效 —— 这是最容易写错、也最难在测试里被发现的一处。
        for (int attempt = 0; attempt < 3; attempt++) {
            IdemRecord hot = loadHot(key);
            if (hot != null) {
                return classify(hot, requestHash);
            }
            ArchiveRow cold = loadArchive(key);
            if (cold != null) {
                if (!cold.requestHash().equals(requestHash)) {
                    return new Claim.Mismatch(cold.requestHash());
                }
                return new Claim.Replayed(cold.responseCode(), null, cold.resourceId(), true);
            }

            try {
                insertInProgress(key, requestHash, nowMillis);
                return new Claim.Granted(key);
            } catch (SQLException e) {
                if (!isUniqueViolation(e)) {
                    throw new DbException("写热记录失败 " + key, e);
                }
            }
            // 插入冲突:别人抢先了,回到循环开头读他写的那条。
        }
        throw new DbException("幂等键反复抢占失败 " + key);
    }

    private Claim classify(IdemRecord r, String requestHash) {
        if (!r.requestHash().equals(requestHash)) {
            return new Claim.Mismatch(r.requestHash());
        }
        if (r.state() == IdemState.COMPLETED) {
            return new Claim.Replayed(r.responseCode(), r.responseBody(), r.resourceId(), false);
        }
        if (r.state() == IdemState.FAILED) {
            return new Claim.Replayed(r.responseCode(), r.responseBody(), r.resourceId(), false);
        }
        return new Claim.InFlight(0);
    }

    @Override
    public void complete(String key, int code, String body, String resourceId, long nowMillis) {
        finish(key, IdemState.COMPLETED, code, body, resourceId, nowMillis);
    }

    @Override
    public void fail(String key, int code, String body, long nowMillis) {
        finish(key, IdemState.FAILED, code, body, null, nowMillis);
    }

    @Override
    public void release(String key) {
        try (Connection c = db.open();
             PreparedStatement ps = c.prepareStatement("DELETE FROM idem_record WHERE idem_key=?")) {
            ps.setString(1, key);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new DbException("释放幂等键失败 " + key, e);
        }
    }

    @Override
    public SweepResult sweep(long nowMillis) {
        long archived = 0;
        long purgedHot = 0;
        long purgedArchive = 0;
        long reclaimed = 0;

        if (!policy.idempotent()) {
            return new SweepResult(0, 0, 0, 0);
        }

        try (Connection c = db.open()) {
            // 0、先回收"卡死的 IN_PROGRESS"。
            //    它们**还没到 expires_at**(业务可能才跑了 2 分钟),但执行者已经不在了。
            //    只按 expires_at 扫会漏掉这批,它们会一直占着键,重试全部 409。
            try (PreparedStatement ps = c.prepareStatement(
                    "DELETE FROM idem_record WHERE state='IN_PROGRESS' AND updated_at <= ?")) {
                ps.setTimestamp(1, new Timestamp(nowMillis - INFLIGHT_TIMEOUT));
                reclaimed += ps.executeUpdate();
            }

            // 1、再看有哪些已终结的热记录到期了。分批,别一次锁全表。
            var expired = new java.util.ArrayList<IdemRecord>();
            try (PreparedStatement ps = c.prepareStatement("""
                    SELECT idem_key, request_hash, state, response_code, response_body,
                           resource_id, updated_at, expires_at
                    FROM idem_record
                    WHERE state <> 'IN_PROGRESS' AND expires_at <= ?
                    ORDER BY expires_at
                    LIMIT 500
                    """)) {
                ps.setTimestamp(1, new Timestamp(nowMillis));
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        expired.add(map(rs));
                    }
                }
            }

            for (IdemRecord r : expired) {
                if (policy.archives()) {
                    insertArchive(c, r, nowMillis);
                    archived++;
                }
                deleteHot(c, r.key());
                purgedHot++;
            }

            // 2、冷记录到期。只删 purge_at 已经过了的;NULL 表示永久保留。
            try (PreparedStatement ps = c.prepareStatement(
                    "DELETE FROM idem_archive WHERE purge_at IS NOT NULL AND purge_at <= ?")) {
                ps.setTimestamp(1, new Timestamp(nowMillis));
                purgedArchive += ps.executeUpdate();
            }
        } catch (SQLException e) {
            throw new DbException("清扫幂等记录失败", e);
        }
        return new SweepResult(archived, purgedHot, purgedArchive, reclaimed);
    }

    @Override
    public long hotRows() {
        return count("idem_record");
    }

    @Override
    public long archiveRows() {
        return count("idem_archive");
    }

    private long count(String table) {
        try (Connection c = db.open();
             PreparedStatement ps = c.prepareStatement("SELECT COUNT(*) FROM " + table);
             ResultSet rs = ps.executeQuery()) {
            rs.next();
            return rs.getLong(1);
        } catch (SQLException e) {
            throw new DbException("统计失败 " + table, e);
        }
    }

    private void insertInProgress(String key, String requestHash, long nowMillis) throws SQLException {
        try (Connection c = db.open();
             PreparedStatement ps = c.prepareStatement("""
                     INSERT INTO idem_record(idem_key, request_hash, state,
                         created_at, updated_at, expires_at)
                     VALUES (?,?,?,?,?,?)
                     """)) {
            Timestamp now = new Timestamp(nowMillis);
            ps.setString(1, key);
            ps.setString(2, requestHash);
            ps.setString(3, IdemState.IN_PROGRESS.name());
            ps.setTimestamp(4, now);
            ps.setTimestamp(5, now);
            ps.setTimestamp(6, new Timestamp(policy.expiresAt(nowMillis)));
            ps.executeUpdate();
        }
    }

    private void finish(String key, IdemState state, int code, String body, String resourceId,
                        long nowMillis) {
        // expires_at 从**完成时刻**重新起算。这里改成从创建时刻起算也说得通,
        // 区别只是"业务跑了很久"时键会不会刚写就过期。我选后者:活得更久一点,
        // 因为过期比多存一天贵得多。
        try (Connection c = db.open();
             PreparedStatement ps = c.prepareStatement("""
                     UPDATE idem_record
                     SET state=?, response_code=?, response_body=?, resource_id=?,
                         updated_at=?, expires_at=?
                     WHERE idem_key=?
                     """)) {
            ps.setString(1, state.name());
            ps.setInt(2, code);
            ps.setString(3, body);
            ps.setString(4, resourceId);
            ps.setTimestamp(5, new Timestamp(nowMillis));
            ps.setTimestamp(6, new Timestamp(policy.expiresAt(nowMillis)));
            ps.setString(7, key);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new DbException("更新热记录失败 " + key, e);
        }
    }

    private void insertArchive(Connection c, IdemRecord r, long nowMillis) throws SQLException {
        Long purge = policy.purgeAt(nowMillis);
        try (PreparedStatement ps = c.prepareStatement("""
                INSERT INTO idem_archive(idem_key, request_hash, response_code,
                    resource_id, archived_at, purge_at)
                VALUES (?,?,?,?,?,?)
                """)) {
            ps.setString(1, r.key());
            ps.setString(2, r.requestHash());
            ps.setInt(3, r.responseCode());
            ps.setString(4, r.resourceId());
            ps.setTimestamp(5, new Timestamp(nowMillis));
            if (purge == null) {
                ps.setNull(6, java.sql.Types.TIMESTAMP);
            } else {
                ps.setTimestamp(6, new Timestamp(purge));
            }
            ps.executeUpdate();
        }
    }

    private void deleteHot(Connection c, String key) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("DELETE FROM idem_record WHERE idem_key=?")) {
            ps.setString(1, key);
            ps.executeUpdate();
        }
    }

    private IdemRecord loadHot(String key) {
        try (Connection c = db.open();
             PreparedStatement ps = c.prepareStatement("""
                     SELECT idem_key, request_hash, state, response_code, response_body,
                            resource_id, updated_at, expires_at
                     FROM idem_record WHERE idem_key=?
                     """)) {
            ps.setString(1, key);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? map(rs) : null;
            }
        } catch (SQLException e) {
            throw new DbException("读热记录失败 " + key, e);
        }
    }

    private ArchiveRow loadArchive(String key) {
        try (Connection c = db.open();
             PreparedStatement ps = c.prepareStatement("""
                     SELECT request_hash, response_code, resource_id
                     FROM idem_archive WHERE idem_key=?
                     """)) {
            ps.setString(1, key);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next()
                        ? new ArchiveRow(rs.getString(1), rs.getInt(2), rs.getString(3))
                        : null;
            }
        } catch (SQLException e) {
            throw new DbException("读冷记录失败 " + key, e);
        }
    }

    private static IdemRecord map(ResultSet rs) throws SQLException {
        return new IdemRecord(
                rs.getString("idem_key"),
                rs.getString("request_hash"),
                IdemState.valueOf(rs.getString("state")),
                rs.getInt("response_code"),
                rs.getString("response_body"),
                rs.getString("resource_id"),
                rs.getTimestamp("updated_at").getTime(),
                rs.getTimestamp("expires_at").getTime());
    }

    private static boolean isUniqueViolation(SQLException e) {
        return "23505".equals(e.getSQLState()) || e.getErrorCode() == 23505
                || e.getErrorCode() == 1062;
    }

    private record ArchiveRow(String requestHash, int responseCode, String resourceId) {
    }
}
