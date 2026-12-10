package com.example.idem.db;

/**
 * 建表语句。三张表,三个约束,正好对应三道防线。
 *
 * <p>这里刻意把三个约束写在同一段 DDL 里,因为它们是**同一个决定**:
 * 幂等不是业务代码里的 if,是 schema 里的约束。
 * 约束写在库里,它就不会被某个漏改的分支绕过;写在代码里,召之即来挥之即去。
 */
public final class Schema {

    public static final String DDL_ORDERS = """
            CREATE TABLE IF NOT EXISTS orders (
              id         VARCHAR(32)   PRIMARY KEY,
              status     VARCHAR(16)   NOT NULL,
              amount     DECIMAL(12,2) NOT NULL,
              version    INT           NOT NULL DEFAULT 0,
              updated_at TIMESTAMP     NOT NULL
            )
            """;

    /**
     * 幂等记录。第一道防线:主键就是幂等键,同一个键只可能有一条记录。
     *
     * <p>response_body 存的是**第一次执行的结果**。这一步经常被省掉,
     * 省掉之后重试的语义就变了:从"给你和第一次一样的答案"变成"再算一遍,
     * 顺便告诉你又成功了一次"。前者是幂等,后者只是没重复生效。
     */
    public static final String DDL_IDEM = """
            CREATE TABLE IF NOT EXISTS idem_record (
              idem_key      VARCHAR(96)  PRIMARY KEY,
              request_hash  VARCHAR(64)  NOT NULL,
              state         VARCHAR(16)  NOT NULL,
              response_code INT,
              response_body CLOB,
              created_at    TIMESTAMP    NOT NULL,
              updated_at    TIMESTAMP    NOT NULL
            )
            """;

    /**
     * 账本。第三道防线:(order_id, entry) 唯一,钱在物理上不可能记两次。
     *
     * <p>这是唯一一条**即使前面全写错了也仍然兜得住**的约束。
     * 前面两道防的是"同一个请求",这一道防的是"同一笔钱"。
     */
    public static final String DDL_LEDGER = """
            CREATE TABLE IF NOT EXISTS ledger (
              id        BIGINT AUTO_INCREMENT PRIMARY KEY,
              order_id  VARCHAR(32)   NOT NULL,
              entry     VARCHAR(16)   NOT NULL,
              amount    DECIMAL(12,2) NOT NULL,
              created_at TIMESTAMP    NOT NULL
            )
            """;

    public static final String IDX_LEDGER_UNIQUE =
            "CREATE UNIQUE INDEX IF NOT EXISTS uk_ledger_order_entry ON ledger(order_id, entry)";

    /**
     * 通知流水。这张表**故意不加唯一索引**,因为"给用户发一条支付成功"这件事,
     * 在数据库里没有天然的唯一样式。它代表所有落在数据库约束之外、却会真花钱的副作用:
     * 短信、推送、调第三方、往 Kafka 里扔一条消息。
     *
     * <p>这一篇要证明的就是:前面两道防线漏了,这里就会多发。而它没有约束可加。
     */
    public static final String DDL_NOTIFY = """
            CREATE TABLE IF NOT EXISTS notify_log (
              id         BIGINT AUTO_INCREMENT PRIMARY KEY,
              order_id   VARCHAR(32) NOT NULL,
              content    VARCHAR(64) NOT NULL,
              created_at TIMESTAMP   NOT NULL
            )
            """;

    private Schema() {
    }

    static void create(Db db) {
        try (var c = db.open(); var st = c.createStatement()) {
            st.execute(DDL_ORDERS);
            st.execute(DDL_IDEM);
            st.execute(DDL_LEDGER);
            st.execute(IDX_LEDGER_UNIQUE);
            st.execute(DDL_NOTIFY);
        } catch (Exception e) {
            throw new DbException("建表失败", e);
        }
    }
}
