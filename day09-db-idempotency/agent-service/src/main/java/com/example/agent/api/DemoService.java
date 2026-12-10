package com.example.agent.api;

import com.example.idem.bench.BenchRow;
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
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * 演示用的编排。每次实验开一张新库,跑完就丢 —— 不然上一次留下的幂等记录
 * 会让这一次的结果看起来"特别好"。
 */
@Service
public class DemoService {

    private static final String ORDER_ID = "O-DEMO";

    private volatile List<BenchRow> cachedBench;

    public RaceResponse race(RaceRequest request) {
        ExecutorMode mode = parseMode(request.mode());
        String scenario = request.scenario() == null ? "S1" : request.scenario();
        int threads = request.threadsOrDefault();

        Db db = Db.inMemory("demo_" + System.nanoTime());
        OrderRepository orders = new OrderRepository();
        LedgerRepository ledger = new LedgerRepository();
        NotifyService notifier = new NotifyService(db);
        ChargeService charge = new ChargeService(db, 3);

        boolean cancelled = "S3".equalsIgnoreCase(scenario);
        Tx.writeVoid(db, c -> orders.create(c, ORDER_ID, BigDecimal.valueOf(299)));
        if (cancelled) {
            Tx.writeVoid(db, c -> orders.advance(c, ORDER_ID, OrderStatus.CREATED,
                    OrderStatus.CANCELLED));
        }

        IdemStore store = switch (mode) {
            case A0_NAIVE -> null;
            case A1_MEMORY -> new MemoryIdemStore(3);
            default -> new JdbcIdemStore(db, mode.persistResult());
        };
        IdempotentExecutor executor = new IdempotentExecutor(mode, store, charge, notifier);

        List<RaceResponse.OutcomeView> views = new ArrayList<>();
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(threads);
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        long t0 = System.currentTimeMillis();

        for (int i = 0; i < threads; i++) {
            int index = i;
            String key = "S2".equalsIgnoreCase(scenario)
                    ? "pay-" + ORDER_ID + "-" + index
                    : "pay-" + ORDER_ID;
            pool.submit(() -> {
                try {
                    start.await();
                    IdemOutcome outcome = executor.charge(key, ORDER_ID, "299");
                    synchronized (views) {
                        views.add(new RaceResponse.OutcomeView(index, outcome.code(),
                                outcome.replayed(), outcome.body()));
                    }
                } catch (Exception e) {
                    synchronized (views) {
                        views.add(new RaceResponse.OutcomeView(index, 500, false,
                                "{\"error\":\"" + e.getClass().getSimpleName() + "\"}"));
                    }
                } finally {
                    done.countDown();
                }
            });
        }
        start.countDown();
        try {
            done.await(30, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        pool.shutdownNow();
        long elapsed = System.currentTimeMillis() - t0;

        views.sort(Comparator.comparingInt(RaceResponse.OutcomeView::thread));
        var order = Tx.read(db, c -> orders.find(c, ORDER_ID));
        long ledgerRows = Tx.read(db, ledger::total);
        long notifyRows = notifier.total();
        int corrupted = cancelled && order.status() == OrderStatus.PAID ? 1 : 0;

        RaceResponse response = RaceResponse.of(mode.label(), scenario, threads,
                List.copyOf(views), ledgerRows, notifyRows, order.status().name(),
                corrupted, elapsed);
        db.dropAll();
        return response;
    }

    public synchronized List<BenchRow> bench() {
        if (cachedBench == null) {
            // 表要跑十几秒,前端不该每次都等它
            cachedBench = List.copyOf(com.example.idem.bench.IdemBench.runAll());
        }
        return cachedBench;
    }

    public List<java.util.Map<String, Object>> modes() {
        List<java.util.Map<String, Object>> list = new ArrayList<>();
        for (ExecutorMode m : ExecutorMode.values()) {
            list.add(java.util.Map.of("value", m.name(), "label", m.label()));
        }
        return list;
    }

    private ExecutorMode parseMode(String mode) {
        if (mode == null || mode.isBlank()) {
            return ExecutorMode.A4_FULL;
        }
        for (ExecutorMode m : ExecutorMode.values()) {
            if (m.name().equalsIgnoreCase(mode) || m.label().equals(mode)) {
                return m;
            }
        }
        return ExecutorMode.A4_FULL;
    }
}
