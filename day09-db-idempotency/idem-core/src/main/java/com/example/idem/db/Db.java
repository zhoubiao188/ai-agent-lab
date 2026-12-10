package com.example.idem.db;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * 一个极简的「数据库」。生产里这是 DataSource + 连接池,这里只有一个目的:
 * 让唯一索引、行锁、事务这些**数据库自己的语义**真的生效。
 *
 * <p>之所以不用 Map/ConcurrentHashMap 模拟,是因为这一篇要讲的东西全在数据库里:
 * 唯一索引的冲突检测是原子的,Map 的 containsKey + put 不是。
 * 用内存结构代替它,等于把要证明的东西假设成了前提。
 */
public final class Db {

    private final String url;

    private Db(String url) {
        this.url = url;
    }

    /** 每个测试/每次评测用独立的库名,互不干扰。 */
    public static Db inMemory(String name) {
        String url = "jdbc:h2:mem:" + name + ";DB_CLOSE_DELAY=-1;MODE=MySQL"
                + ";LOCK_TIMEOUT=10000";
        Db db = new Db(url);
        Schema.create(db);
        return db;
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
