package com.example.idem.bench;

import com.example.idem.db.Db;
import com.example.idem.db.Tx;
import com.example.idem.engine.ExecutorMode;
import com.example.idem.engine.IdemOutcome;
import com.example.idem.engine.IdempotentExecutor;
import com.example.idem.idem.IdemStore;
import com.example.idem.idem.JdbcIdemStore;
import com.example.idem.idem.MemoryIdemStore;
import com.example.idem.ledger.LedgerRepository;
import com.example.idem.notify.NotifyService;
import com.example.idem.order.ChargeService;
import com.example.idem.order.OrderRepository;
import com.example.idem.order.OrderStatus;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 并发评测。三个剧本,五个配置,每个配置一张干净的表。
 *
 * <p>S1 同键重复:12 个线程拿着**同一个幂等键**同时打进来。
 * 这是"用户手抖点了三下 + 前端超时自动重试"。
 *
 * <p>S2 异键同意图:12 个线程拿着**不同的键**,都想把同一张订单推到 PAID。
 * 这是"Agent 重规划后换了键""网关重试时换了键""两个入口都能付"。
 * 幂等键在这个剧本里彻底失效 —— 因为键确实不一样,请求确实是新的。
 *
 * <p>S3 已取消的订单:60 张已经 CANCELLED 的订单,12 个线程去付。
 * 这不是并发问题,是**状态机问题**:没有 WHERE 条件,谁都能把 CANCELLED 改成 PAID。
 */
public final class IdemBench {

    private static final int ORDERS = 60;
    private static final int THREADS = 12;

    private IdemBench() {
    }

    public static List<BenchRow> runAll() {
        List<BenchRow> rows = new ArrayList<>();
        for (ExecutorMode mode : ExecutorMode.values()) {
            rows.add(run(mode, Scenario.SAME_KEY));
            rows.add(run(mode, Scenario.DIFFERENT_KEYS));
            rows.add(run(mode, Scenario.CANCELLED_ORDER));
        }
        return rows;
    }

    public enum Scenario {
        SAME_KEY("S1 同键重复", false),
        DIFFERENT_KEYS("S2 异键同意图", false),
        CANCELLED_ORDER("S3 已取消订单", true);

        private final String label;
        private final boolean seededCancelled;

        Scenario(String label, boolean seededCancelled) {
            this.label = label;
            this.seededCancelled = seededCancelled;
        }

        public String label() {
            return label;
        }
    }

    public static BenchRow run(ExecutorMode mode, Scenario scenario) {
        String dbName = "bench_" + mode.name() + "_" + scenario.name() + "_" + System.nanoTime();
        Db db = Db.inMemory(dbName);
        OrderRepository orders = new OrderRepository();
        LedgerRepository ledger = new LedgerRepository();
        NotifyService notifier = new NotifyService(db);
        ChargeService charge = new ChargeService(db, 3);

        for (int i = 0; i < ORDERS; i++) {
            String id = orderId(i);
            Tx.writeVoid(db, c -> orders.create(c, id, BigDecimal.valueOf(299)));
            if (scenario.seededCancelled) {
                Tx.writeVoid(db, c -> orders.advance(c, id, OrderStatus.CREATED,
                        OrderStatus.CANCELLED));
            }
        }

        IdemStore store = switch (mode) {
            case A0_NAIVE -> null;
            case A1_MEMORY -> new MemoryIdemStore(3);
            default -> new JdbcIdemStore(db, mode.persistResult());
        };
        IdempotentExecutor executor = new IdempotentExecutor(mode, store, charge, notifier);

        AtomicInteger accepted = new AtomicInteger();
        AtomicInteger rejected = new AtomicInteger();
        AtomicInteger errors = new AtomicInteger();

        long t0 = System.currentTimeMillis();
        ExecutorService pool = Executors.newFixedThreadPool(THREADS);
        try {
            for (int i = 0; i < ORDERS; i++) {
                String id = orderId(i);
                CountDownLatch start = new CountDownLatch(1);
                CountDownLatch done = new CountDownLatch(THREADS);
                for (int t = 0; t < THREADS; t++) {
                    String key = scenario == Scenario.SAME_KEY
                            ? "pay-" + id
                            : "pay-" + id + "-" + t;
                    pool.submit(() -> {
                        try {
                            start.await();
                            IdemOutcome outcome = executor.charge(key, id, "299");
                            if (outcome.ok()) {
                                accepted.incrementAndGet();
                            } else if (outcome.code() >= 500) {
                                errors.incrementAndGet();
                            } else {
                                rejected.incrementAndGet();
                            }
                        } catch (Exception e) {
                            errors.incrementAndGet();
                        } finally {
                            done.countDown();
                        }
                    });
                }
                start.countDown();
                done.await(30, TimeUnit.SECONDS);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            pool.shutdownNow();
        }
        long elapsed = System.currentTimeMillis() - t0;

        long ledgerRows = Tx.read(db, ledger::total);
        long notifyRows = notifier.total();
        int corrupted = scenario.seededCancelled
                ? Math.toIntExact(Tx.read(db, c -> orders.countByStatus(c, OrderStatus.PAID)))
                : 0;

        BenchRow row = new BenchRow(
                mode.label(),
                scenario.label(),
                ORDERS,
                ORDERS * THREADS,
                accepted.get(),
                rejected.get(),
                errors.get(),
                corrupted,
                round(ledgerRows / (double) ORDERS),
                round(notifyRows / (double) ORDERS),
                elapsed);
        db.dropAll();
        return row;
    }

    private static String orderId(int i) {
        return String.format("O%04d", i);
    }

    private static double round(double v) {
        return Math.round(v * 100) / 100.0;
    }
}
