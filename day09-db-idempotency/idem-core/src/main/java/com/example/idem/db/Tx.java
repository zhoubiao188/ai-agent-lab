package com.example.idem.db;

import java.sql.Connection;
import java.sql.SQLException;

/**
 * 事务模板。只有几十行,但它决定了这一篇的结论:
 *
 * <p>「记账 + 改状态」必须在同一个事务里。少一步,库就会出现
 * 一条 PAID 的订单没有对应流水,或者一笔扣款挂在一个已取消的订单上。
 * 这两种残局都不是幂等能救的 —— 幂等管"重复",管不了"半个"。
 */
public final class Tx {

    /** 允许抛 SQLException 的函数式接口,省掉每个 lambda 里的 try/catch。 */
    @FunctionalInterface
    public interface SqlFunction<T> {
        T apply(Connection c) throws SQLException;
    }

    @FunctionalInterface
    public interface SqlConsumer {
        void accept(Connection c) throws SQLException;
    }

    private Tx() {
    }

    public static <T> T write(Db db, SqlFunction<T> body) {
        try (Connection c = db.open()) {
            c.setAutoCommit(false);
            try {
                T result = body.apply(c);
                c.commit();
                return result;
            } catch (SQLException e) {
                rollback(c);
                throw new DbException("事务执行失败", e);
            } catch (RuntimeException e) {
                rollback(c);
                throw e;
            }
        } catch (SQLException e) {
            throw new DbException("事务失败", e);
        }
    }

    public static void writeVoid(Db db, SqlConsumer body) {
        write(db, c -> {
            body.accept(c);
            return null;
        });
    }

    public static <T> T read(Db db, SqlFunction<T> body) {
        try (Connection c = db.open()) {
            return body.apply(c);
        } catch (SQLException e) {
            throw new DbException("查询失败", e);
        }
    }

    private static void rollback(Connection c) {
        try {
            c.rollback();
        } catch (SQLException ignored) {
            // 连接已经断了,rollback 失败也没别的可做
        }
    }
}
