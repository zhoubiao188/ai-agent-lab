package com.example.life.db;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * 极简「数据库」。生产里这是 DataSource + 连接池,这里只有一个目的:
 * 让唯一索引、条件更新的**数据库自己的语义**真的生效。
 *
 * <p>这一篇评测的两件事——"键过期后重放会不会重复扣款"和"归档后还能不能认出老请求"——
 * 都必须在真的约束上验证。用 ConcurrentHashMap 模拟,等于把要证明的结论假设成前提。
 */
public final class Db {

    private final String url;

    private Db(String url) {
        this.url = url;
    }

    /**
     * @param withLedgerConstraint 是否给账本加 (order_id, entry) 唯一索引。
     *                             这是一个**独立变量**:它对应"业务事实层有没有硬约束",
     *                             与幂等键活多久完全无关,所以必须能单独开关。
     */
    public static Db inMemory(String name, boolean withLedgerConstraint) {
        String url = "jdbc:h2:mem:" + name + ";DB_CLOSE_DELAY=-1;MODE=MySQL;LOCK_TIMEOUT=10000";
        Db db = new Db(url);
        db.init(withLedgerConstraint);
        return db;
    }

    private void init(boolean withLedgerConstraint) {
        try (Connection c = open(); Statement st = c.createStatement()) {
            st.execute(Schema.DDL_ORDERS);
            st.execute(Schema.DDL_IDEM_HOT);
            st.execute(Schema.DDL_IDEM_ARCHIVE);
            st.execute(Schema.DDL_LEDGER);
            st.execute(Schema.DDL_NOTIFY);
            st.execute(Schema.IDX_HOT_EXPIRES);
            st.execute(Schema.IDX_ARCHIVE_PURGE);
            if (withLedgerConstraint) {
                st.execute(Schema.IDX_LEDGER_UNIQUE);
            }
        } catch (SQLException e) {
            throw new DbException("建表失败", e);
        }
    }

    public Connection open() throws SQLException {
        Connection c = DriverManager.getConnection(url, "sa", "");
        c.setAutoCommit(true);
        return c;
    }

    public void dropAll() {
        try (Connection c = open(); Statement st = c.createStatement()) {
            st.execute("DROP ALL OBJECTS");
        } catch (SQLException e) {
            throw new DbException("清库失败", e);
        }
    }
}
