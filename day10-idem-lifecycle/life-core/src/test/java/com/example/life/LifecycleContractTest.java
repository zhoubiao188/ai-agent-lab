package com.example.life;

import com.example.life.clock.Clock;
import com.example.life.db.Db;
import com.example.life.engine.LifecycleExecutor;
import com.example.life.life.IdemStore;
import com.example.life.life.JdbcIdemStore;
import com.example.life.notify.NotifyService;
import com.example.life.order.ChargeService;
import com.example.life.order.PaymentGateway;
import com.example.life.retention.RetentionPolicy;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 契约测试。每个 case 对应文章里一句断言,不接受"大概是这样"。
 */
class LifecycleContractTest {

    private static final long HOUR = 3_600_000L;
    private static final long DAY = 86_400_000L;
    private static final long T0 = 1_800_000_000_000L;

    /** 一套跑起来的夹具。ledgerConstraint 是独立开关,不当它是 TTL 的附属品。 */
    private record Fixture(Db db, Clock.Virtual clock, IdemStore store, PaymentGateway gateway,
                           NotifyService notifier, ChargeService charges,
                           LifecycleExecutor executor) {

        static Fixture of(String name, RetentionPolicy policy, boolean ledgerConstraint) {
            Db db = Db.inMemory(name + "-" + System.nanoTime(), ledgerConstraint);
            Clock.Virtual clock = new Clock.Virtual(T0);
            IdemStore store = new JdbcIdemStore(db, policy);
            PaymentGateway gateway = new PaymentGateway(db, ledgerConstraint);
            ChargeService charges = new ChargeService(db, gateway);
            NotifyService notify = new NotifyService(db);
            LifecycleExecutor exec = new LifecycleExecutor(policy, store, charges, notify);
            charges.createOrder("O1", "SKU-1", new BigDecimal("19.90"), T0);
            return new Fixture(db, clock, store, gateway, notify, charges, exec);
        }

        LifecycleExecutor.Outcome pay() {
            return executor.charge("u:k1", "O1", "SKU-1", new BigDecimal("19.90"),
                    clock.nowMillis());
        }

        /** 制造一次"钱出去了、单没改"。只制造一次,用来模拟进程被杀。 */
        void crashOnceAfterCharge() {
            AtomicBoolean fired = new AtomicBoolean(false);
            charges.crashPlan(o -> fired.compareAndSet(false, true));
        }
    }

    @Test
    void 同键同体_热窗口内必须拿到一模一样的响应() {
        Fixture f = Fixture.of("same-key", RetentionPolicy.fixedOneDay(), true);

        var first = f.pay();
        f.clock.advance(3 * HOUR);
        var second = f.pay();

        assertEquals(200, first.code());
        assertTrue(first.applied(), "第一次必须真的扣款");
        assertEquals(first.body(), second.body(), "重放要求响应字节级一致");
        assertEquals(1, f.gateway.chargeRows("O1"), "账本只能有一笔");
        assertEquals(1, f.notifier.countFor("O1"), "通知只能发一条");
    }

    @Test
    void 硬删24小时_超窗重试必须第二次扣款() {
        Fixture f = Fixture.of("hard-24h", RetentionPolicy.fixedOneDay(), false);
        f.crashOnceAfterCharge();

        // 第一次:钱出去了,单停在 CREATED,幂等记录是 FAILED
        var first = f.pay();
        assertEquals(500, first.code());
        assertEquals(1, f.gateway.chargeRows("O1"));
        assertEquals("CREATED", f.charges.statusOf("O1"));

        // 窗口内重试:键还在,重放同一个 500,不会再扣
        f.clock.advance(2 * HOUR);
        assertEquals(500, f.pay().code());
        assertEquals(1, f.gateway.chargeRows("O1"), "TTL 内重试被键挡住");

        // 超过 TTL:键被硬删。重试重新执行,状态还是 CREATED,于是再扣一次。
        f.clock.advance(25 * HOUR);
        f.store.sweep(f.clock.nowMillis());
        assertEquals(0, f.store.hotRows(), "心跳一样准的清扫之后,键已经不在了");

        var retry = f.pay();
        assertEquals(200, retry.code(), "这次是 200,客户端根本看不出重复");
        assertTrue(retry.applied(), "第二次真的又扣了一次钱");
        assertEquals(2, f.gateway.chargeRows("O1"), "账本两笔");
        // 短信只有一条:因为第一次崩在发通知之前。这就是中间态重复扣款最阴的地方 ——
        // 用户那侧看起来一切正常,账上却多了钱。
        assertEquals(1, f.notifier.countFor("O1"));
    }

    @Test
    void 归档之后_键死了但事实还认得出来() {
        Fixture f = Fixture.of("archive", RetentionPolicy.tiered(), false);

        var first = f.pay();
        f.clock.advance(25 * HOUR);
        f.store.sweep(f.clock.nowMillis());
        assertEquals(0, f.store.hotRows(), "热表已清空");
        assertEquals(1, f.store.archiveRows(), "冷表留了墓碑");

        var retry = f.pay();
        assertEquals(200, retry.code());
        assertTrue(retry.body().contains("\"durable\":true"), "响应要能说明这是归档重放");
        assertEquals(1, f.gateway.chargeRows("O1"), "钱只出去一次");
        assertEquals(1, f.notifier.countFor("O1"), "通知只发一条");
        assertNotEquals(first.body(), retry.body(), "但响应体降级了,这是归档的代价");
    }

    @Test
    void 冷表到期被清掉_重试重新扣款() {
        RetentionPolicy policy = new RetentionPolicy("short-archive", DAY,
                RetentionPolicy.ExpiryAction.ARCHIVE, 30 * DAY, true);
        Fixture f = Fixture.of("archive-purge", policy, false);
        f.crashOnceAfterCharge();

        assertEquals(500, f.pay().code());
        f.clock.advance(25 * HOUR);
        f.store.sweep(f.clock.nowMillis());
        assertEquals(1, f.store.archiveRows());

        f.clock.advance(40 * DAY);
        f.store.sweep(f.clock.nowMillis());
        assertEquals(0, f.store.archiveRows(), "30 天冷保留到期,墓碑也没了");

        var retry = f.pay();
        assertTrue(retry.applied(), "墓碑到期后,又扣了一次");
        assertEquals(2, f.gateway.chargeRows("O1"));
    }

    @Test
    void 账本唯一_键过期也不会重复扣款_但响应会漂移() {
        Fixture f = Fixture.of("ledger-constraint", RetentionPolicy.fixedOneDayWithLedger(), true);
        f.crashOnceAfterCharge();

        assertEquals(500, f.pay().code());
        f.clock.advance(25 * HOUR);
        f.store.sweep(f.clock.nowMillis());
        var retry = f.pay();

        assertEquals(200, retry.code());
        assertEquals(1, f.gateway.chargeRows("O1"), "钱被唯一索引挡住了");
        // 反过来的代价:钱只出去一次,但通知一条也没发出去(第一次就崩在通知之前)。
        // 唯一索引挡得住重复,挡不住"漏"。
        assertEquals(0, f.notifier.countFor("O1"));
        assertEquals("CREATED", f.charges.statusOf("O1"),
                "订单还停在 CREATED:没重复扣款 ≠ 处理完了");
    }

    @Test
    void 同键不同体_必须422而不是拿旧结果糊弄() {
        Fixture f = Fixture.of("mismatch", RetentionPolicy.fixedOneDay(), true);

        f.pay();
        var changed = f.executor.charge("u:k1", "O1", "SKU-1", new BigDecimal("9.90"),
                f.clock.nowMillis());

        assertEquals(422, changed.code());
        assertEquals(1, f.gateway.chargeRows("O1"));
    }

    @Test
    void 业务拒绝要放掉键_否则用户永远改不对() {
        Fixture f = Fixture.of("release", RetentionPolicy.fixedOneDay(), true);

        var missing = f.executor.charge("u:k2", "NOT-EXIST", "SKU-1", new BigDecimal("19.90"),
                f.clock.nowMillis());
        assertEquals(404, missing.code());
        assertEquals(0, f.store.hotRows(), "4xx 之后键必须被放掉");

        var ok = f.executor.charge("u:k2", "O1", "SKU-1", new BigDecimal("19.90"),
                f.clock.nowMillis());
        assertEquals(200, ok.code());
        assertTrue(ok.applied());
    }

    @Test
    void 清扫必须幂等_跑两次不能把墓碑变成两条() {
        Fixture f = Fixture.of("sweep-idem", RetentionPolicy.tiered(), false);

        f.pay();
        f.clock.advance(25 * HOUR);
        var first = f.store.sweep(f.clock.nowMillis());
        var second = f.store.sweep(f.clock.nowMillis());

        assertEquals(1, first.archived());
        assertEquals(0, second.archived(), "第二次没有可归档的了");
        assertEquals(1, f.store.archiveRows());
        assertEquals(0, second.purgedArchive());
    }

    @Test
    void 执行中的键超时前不能被回收_否则并发请求会双双执行() {
        Db db = Db.inMemory("inflight-" + System.nanoTime(), true);
        RetentionPolicy policy = RetentionPolicy.fixedOneDay();
        JdbcIdemStore store = new JdbcIdemStore(db, policy);
        Clock.Virtual clock = new Clock.Virtual(T0);

        assertEquals(true, store.tryClaim("u:k9", "hash", clock.nowMillis())
                instanceof com.example.life.life.Claim.Granted);

        clock.advance(30_000L);
        assertEquals(0, store.sweep(clock.nowMillis()).reclaimedInflight(),
                "30 秒还在超时窗口内,不能动");

        clock.advance(40_000L);
        assertEquals(1, store.sweep(clock.nowMillis()).reclaimedInflight(),
                "超过 60 秒认定为死执行者,回收");
        assertEquals(0, store.hotRows());
    }

    @Test
    void 内容哈希键会误杀真实复购() {
        var first = com.example.life.key.KeyStrategy.CONTENT_HASH.keyFor(
                new com.example.life.key.KeyStrategy.KeyContext("user-1", "t1", 3, "A1",
                        "SKU-1", "19.90", "ck-1"));
        var second = com.example.life.key.KeyStrategy.CONTENT_HASH.keyFor(
                new com.example.life.key.KeyStrategy.KeyContext("user-1", "t2", 3, "A2",
                        "SKU-1", "19.90", "ck-2"));

        assertEquals(first, second, "两次真实复购,键是同一个 —— 第二次会被判成重复");
    }
}
