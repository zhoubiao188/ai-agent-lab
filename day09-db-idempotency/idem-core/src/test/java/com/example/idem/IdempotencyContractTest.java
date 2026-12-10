package com.example.idem;

import com.example.idem.db.Db;
import com.example.idem.db.Tx;
import com.example.idem.engine.ExecutorMode;
import com.example.idem.engine.IdemOutcome;
import com.example.idem.engine.IdempotentExecutor;
import com.example.idem.idem.JdbcIdemStore;
import com.example.idem.ledger.DuplicateEntry;
import com.example.idem.ledger.LedgerRepository;
import com.example.idem.notify.NotifyService;
import com.example.idem.order.ChargeService;
import com.example.idem.order.OrderRepository;
import com.example.idem.order.OrderStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 幂等的"合同":这些行为一旦破了,调用方就会开始重复付钱。
 * 每条测试都对应文章里一句具体的结论。
 */
class IdempotencyContractTest {

    private Db db;
    private OrderRepository orders;
    private LedgerRepository ledger;
    private NotifyService notifier;
    private ChargeService charge;

    @BeforeEach
    void setUp() {
        db = Db.inMemory("contract_" + System.nanoTime());
        orders = new OrderRepository();
        ledger = new LedgerRepository();
        notifier = new NotifyService(db);
        charge = new ChargeService(db);
        Tx.writeVoid(db, c -> orders.create(c, "O1", BigDecimal.valueOf(299)));
    }

    private IdempotentExecutor executor(ExecutorMode mode) {
        return new IdempotentExecutor(mode,
                mode == ExecutorMode.A0_NAIVE ? null : new JdbcIdemStore(db, mode.persistResult()),
                charge, notifier);
    }

    @Test
    @DisplayName("同一个键重放,拿到的响应体逐字节相同")
    void replayReturnsIdenticalBody() {
        IdempotentExecutor ex = executor(ExecutorMode.A3_UNIQUE_RESULT);
        IdemOutcome first = ex.charge("k1", "O1", "299");
        IdemOutcome second = ex.charge("k1", "O1", "299");

        assertEquals(200, first.code());
        assertEquals(200, second.code());
        assertEquals(first.body(), second.body());
        assertFalse(first.replayed());
        assertTrue(second.replayed());
        // 钱只扣一次,通知只发一条
        assertEquals(1, (int) Tx.read(db, c -> ledger.count(c, "O1", "CHARGE")));
        assertEquals(1L, notifier.count("O1"));
    }

    @Test
    @DisplayName("同一个键换了请求体,必须报错而不是返回旧结果")
    void sameKeyDifferentPayloadIsRejected() {
        IdempotentExecutor ex = executor(ExecutorMode.A3_UNIQUE_RESULT);
        ex.charge("k1", "O1", "299");
        IdemOutcome second = ex.charge("k1", "O1", "1");

        assertEquals(422, second.code());
        assertFalse(second.ok());
    }

    @Test
    @DisplayName("业务 4xx 要释放键:用户改完参数可以用同一个键重试")
    void businessRejectionReleasesKey() {
        Tx.writeVoid(db, c -> orders.advance(c, "O1", OrderStatus.CREATED,
                OrderStatus.CANCELLED));

        IdempotentExecutor ex = executor(ExecutorMode.A4_FULL);
        IdemOutcome rejected = ex.charge("k9", "O1", "299");
        assertEquals(409, rejected.code());

        // 键被放掉了,所以同一个键不会返回"重放",而是重新走一遍业务
        assertNull(ex.store().peek("k9"));
    }

    @Test
    @DisplayName("系统故障要保留键:重试直接退回同一个 5xx,不再打一次下游")
    void systemFailureKeepsKey() {
        IdempotentExecutor ex = executor(ExecutorMode.A3_UNIQUE_RESULT);
        IdemOutcome first = ex.run("k500", "hash", () -> {
            throw new IllegalStateException("下游炸了");
        });
        assertEquals(500, first.code());

        IdemOutcome second = ex.run("k500", "hash", () -> {
            throw new IllegalStateException("不该被调用");
        });
        assertEquals(500, second.code());
        assertTrue(second.replayed());
        assertEquals(first.body(), second.body());
    }

    @Test
    @DisplayName("状态机拒绝跳步:已取消的订单不能被改成已支付")
    void stateMachineRejectsIllegalTransition() {
        Tx.writeVoid(db, c -> orders.advance(c, "O1", OrderStatus.CREATED,
                OrderStatus.CANCELLED));
        IdemOutcome outcome = executor(ExecutorMode.A4_FULL).charge("k2", "O1", "299");

        assertEquals(409, outcome.code());
        assertEquals(OrderStatus.CANCELLED, Tx.read(db, c -> orders.find(c, "O1")).status());
        assertEquals(0, (int) Tx.read(db, c -> ledger.count(c, "O1", "CHARGE")));
        assertEquals(0L, notifier.count("O1"));
    }

    @Test
    @DisplayName("条件更新第二次必然 affected=0,这就是 CAS 的全部")
    void conditionalUpdateOnlyWinsOnce() {
        boolean first = Tx.read(db, c -> orders.advance(c, "O1", OrderStatus.CREATED,
                OrderStatus.PAID));
        boolean second = Tx.read(db, c -> orders.advance(c, "O1", OrderStatus.CREATED,
                OrderStatus.PAID));

        assertTrue(first);
        assertFalse(second);
    }

    @Test
    @DisplayName("账本唯一索引拒绝第二笔,而且不会把第一笔弄坏")
    void ledgerUniqueIndexRejectsSecondEntry() {
        Tx.writeVoid(db, c -> ledger.append(c, "O1", "CHARGE", BigDecimal.valueOf(299)));
        assertThrows(DuplicateEntry.class, () ->
                Tx.writeVoid(db, c -> ledger.append(c, "O1", "CHARGE", BigDecimal.valueOf(299))));
        assertEquals(1, (int) Tx.read(db, c -> ledger.count(c, "O1", "CHARGE")));
    }

    @Test
    @DisplayName("12 个不同键抢同一次跃迁:只有 1 次真的生效")
    void onlyOneOfTwelveDifferentKeysApplies() throws Exception {
        IdempotentExecutor ex = executor(ExecutorMode.A4_FULL);
        int threads = 12;
        AtomicInteger applied = new AtomicInteger();
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(threads);
        ExecutorService pool = Executors.newFixedThreadPool(threads);

        for (int i = 0; i < threads; i++) {
            String key = "k-" + i;
            pool.submit(() -> {
                try {
                    start.await();
                    IdemOutcome outcome = ex.charge(key, "O1", "299");
                    // 200 且不是重放,才是"这次真的是我干的"
                    if (outcome.ok() && !outcome.replayed()
                            && outcome.body().contains("\"CHARGED\"")) {
                        applied.incrementAndGet();
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    done.countDown();
                }
            });
        }
        start.countDown();
        assertTrue(done.await(20, TimeUnit.SECONDS));
        pool.shutdownNow();

        assertEquals(1, applied.get());
        assertEquals(1, (int) Tx.read(db, c -> ledger.count(c, "O1", "CHARGE")));
        assertEquals(1L, notifier.count("O1"));
    }
}
