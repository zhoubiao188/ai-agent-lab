package com.example.life.db;

/**
 * 建表语句。这一篇的核心不在"有没有幂等表",而在**幂等表里的记录能活多久**,
 * 所以 schema 里必须显式出现三样东西:
 *
 * <p>1、`expires_at`:热记录的死亡时间。这是全文要打的靶子。
 * <p>2、`idem_archive`:冷记录。键死了之后,"这件事发生过"这个事实不能跟着死。
 * <p>3、`ledger` 上的唯一索引:兜底。它是唯一一个**不依赖任何 TTL** 的约束。
 *
 * <p>很多人只做第 1 个,于是把"能不能重放"和"记录还在不在"绑成了一件事。
 * 这一篇要证明:这两件事可以、也必须分开。
 */
public final class Schema {

    public static final String DDL_ORDERS = """
            CREATE TABLE IF NOT EXISTS orders (
              id         VARCHAR(40)   PRIMARY KEY,
              sku        VARCHAR(40)   NOT NULL,
              status     VARCHAR(16)   NOT NULL,
              amount     DECIMAL(12,2) NOT NULL,
              updated_at TIMESTAMP     NOT NULL
            )
            """;

    /**
     * 热表。带 expires_at,意味着"什么时候能删"是**写进来的时候就决定好的**,
     * 而不是某天运维看表大了顺手 truncate。
     */
    public static final String DDL_IDEM_HOT = """
            CREATE TABLE IF NOT EXISTS idem_record (
              idem_key      VARCHAR(120) PRIMARY KEY,
              request_hash  VARCHAR(64)  NOT NULL,
              state         VARCHAR(16)  NOT NULL,
              response_code INT,
              response_body CLOB,
              resource_id   VARCHAR(40),
              created_at    TIMESTAMP    NOT NULL,
              updated_at    TIMESTAMP    NOT NULL,
              expires_at    TIMESTAMP    NOT NULL
            )
            """;

    /**
     * 冷表。只留四样:键、请求指纹、响应码、资源 ID。
     *
     * <p>注意 `resource_id`:归档之后重放,原响应体已经没了,但还知道"这单最终是哪个资源",
     * 客户端可以拿它去查详情。这一列是"归档还能用"和"归档只是留个墓碑"的分界线。
     */
    public static final String DDL_IDEM_ARCHIVE = """
            CREATE TABLE IF NOT EXISTS idem_archive (
              idem_key      VARCHAR(120) PRIMARY KEY,
              request_hash  VARCHAR(64)  NOT NULL,
              response_code INT          NOT NULL,
              resource_id   VARCHAR(40),
              archived_at   TIMESTAMP    NOT NULL,
              purge_at      TIMESTAMP
            )
            """;

    /** 账本。唯一索引 (order_id, entry) 是全文唯一一条与时间无关的约束。 */
    public static final String DDL_LEDGER = """
            CREATE TABLE IF NOT EXISTS ledger (
              id         BIGINT AUTO_INCREMENT PRIMARY KEY,
              order_id   VARCHAR(40)   NOT NULL,
              entry      VARCHAR(16)   NOT NULL,
              amount     DECIMAL(12,2) NOT NULL,
              created_at TIMESTAMP     NOT NULL
            )
            """;

    public static final String IDX_LEDGER_UNIQUE =
            "CREATE UNIQUE INDEX IF NOT EXISTS uk_ledger_order_entry ON ledger(order_id, entry)";

    /** 通知流水:落在数据库约束之外、却会真花钱的副作用。 */
    public static final String DDL_NOTIFY = """
            CREATE TABLE IF NOT EXISTS notify_log (
              id         BIGINT AUTO_INCREMENT PRIMARY KEY,
              order_id   VARCHAR(40) NOT NULL,
              content    VARCHAR(64) NOT NULL,
              created_at TIMESTAMP   NOT NULL
            )
            """;

    /** 索引:清扫任务按 expires_at 扫描,没有它就是全表扫。 */
    public static final String IDX_HOT_EXPIRES =
            "CREATE INDEX IF NOT EXISTS idx_idem_expires ON idem_record(expires_at)";
    public static final String IDX_ARCHIVE_PURGE =
            "CREATE INDEX IF NOT EXISTS idx_archive_purge ON idem_archive(purge_at)";

    private Schema() {
    }
}
