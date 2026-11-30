package com.example.agent.world;

import com.example.settle.saga.SagaTool;
import com.example.settle.saga.ToolResult;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 一个够用的仿真世界:订单表、库存、支付网关流水、消息。
 *
 * <p>它刻意做对了两件事(因为真实下游也会做对):
 *   1. 幂等 —— 同一个幂等键重复调用,只真正执行一次;
 *   2. 流水不撒谎 —— 钱动了就有一条,不管调用方有没有收到响应。
 * 剩下所有的错,都来自"调用方怎么理解这次调用"。
 */
public final class World {

    public enum OrderStatus {NONE, PENDING, PAID, SHIPPED, CANCELLED}

    public record Txn(String sagaId, String key, String tool, boolean debit, BigDecimal amount,
                      String statementId) {
    }

    private final Map<String, OrderStatus> orders = new ConcurrentHashMap<>();
    private final Map<String, Integer> stock = new ConcurrentHashMap<>();
    private final Map<String, ToolResult> applied = new ConcurrentHashMap<>();
    private final List<Txn> ledger = new CopyOnWriteArrayList<>();
    private final List<String> notices = new CopyOnWriteArrayList<>();
    private final AtomicInteger calls = new AtomicInteger();
    private final AtomicInteger seq = new AtomicInteger();
    private volatile FaultPlan faults = new FaultPlan();

    public void reset() {
        orders.clear();
        stock.clear();
        applied.clear();
        ledger.clear();
        notices.clear();
        calls.set(0);
        seq.set(0);
        faults = new FaultPlan();
    }

    public FaultPlan faults() {
        return faults;
    }

    public void faults(FaultPlan plan) {
        this.faults = plan;
    }

    public int calls() {
        return calls.get();
    }

    public List<Txn> ledger() {
        return List.copyOf(ledger);
    }

    public Map<String, OrderStatus> orders() {
        return Map.copyOf(orders);
    }

    public OrderStatus status(String orderId) {
        return orders.getOrDefault(orderId, OrderStatus.NONE);
    }

    public List<String> notices() {
        return List.copyOf(notices);
    }

    public Map<String, SagaTool> tools() {
        Map<String, SagaTool> tools = new LinkedHashMap<>();
        tools.put("createOrder", tool("createOrder", args -> {
            orders.put(orderId(args), OrderStatus.PENDING);
            return Map.of("orderId", orderId(args));
        }));
        tools.put("cancelOrder", tool("cancelOrder", args -> {
            orders.put(orderId(args), OrderStatus.CANCELLED);
            return Map.of("orderId", orderId(args));
        }));
        tools.put("reserveStock", tool("reserveStock", args -> {
            String sku = String.valueOf(args.get("sku"));
            int qty = ((Number) args.get("qty")).intValue();
            int left = stock.getOrDefault(sku, 10_000) - qty;
            if (left < 0) {
                throw new IllegalStateException("库存不足");
            }
            stock.put(sku, left);
            return Map.of("sku", sku, "left", left);
        }));
        tools.put("releaseStock", tool("releaseStock", args -> {
            String sku = String.valueOf(args.get("sku"));
            int qty = ((Number) args.get("qty")).intValue();
            stock.merge(sku, qty, Integer::sum);
            return Map.of("sku", sku, "released", qty);
        }));
        tools.put("charge", tool("charge", args -> {
            BigDecimal amount = amount(args);
            String id = "ST-" + seq.incrementAndGet();
            ledger.add(new Txn(sagaOf(args), String.valueOf(args.get("_key")), "charge",
                    true, amount, id));
            return Map.of("txnId", id, "amount", amount.toPlainString());
        }));
        tools.put("refund", tool("refund", args -> {
            BigDecimal amount = amount(args);
            String id = "ST-" + seq.incrementAndGet();
            ledger.add(new Txn(sagaOf(args), String.valueOf(args.get("_key")), "refund",
                    false, amount, id));
            return Map.of("txnId", id, "amount", amount.toPlainString());
        }));
        tools.put("markPaid", tool("markPaid", args -> {
            orders.put(orderId(args), OrderStatus.PAID);
            return Map.of("orderId", orderId(args));
        }));
        tools.put("markPending", tool("markPending", args -> {
            orders.put(orderId(args), OrderStatus.PENDING);
            return Map.of("orderId", orderId(args));
        }));
        tools.put("ship", tool("ship", args -> {
            orders.put(orderId(args), OrderStatus.SHIPPED);
            return Map.of("orderId", orderId(args), "waybill", "SF" + seq.incrementAndGet());
        }));
        tools.put("notify", tool("notify", args -> {
            notices.add(orderId(args));
            return Map.of("notified", orderId(args));
        }));
        return tools;
    }

    private interface Body {
        Map<String, Object> run(Map<String, Object> args);
    }

    private SagaTool tool(String name, Body body) {
        return new SagaTool() {
            @Override
            public String name() {
                return name;
            }

            @Override
            public ToolResult call(Map<String, Object> args, String idempotencyKey) {
                calls.incrementAndGet();
                Map<String, Object> enriched = new LinkedHashMap<>(args);
                enriched.put("_key", idempotencyKey);

                FaultMode mode = faults.modeForKey(idempotencyKey);
                if (mode == FaultMode.FAIL_BEFORE || mode == FaultMode.TIMEOUT_BEFORE) {
                    return FaultPlan.applyShallow(mode);
                }

                ToolResult previous = applied.get(idempotencyKey);
                if (previous == null) {
                    Map<String, Object> payload;
                    try {
                        payload = body.run(enriched);
                    } catch (IllegalStateException e) {
                        ToolResult fatal = ToolResult.fatal(e.getMessage());
                        applied.put(idempotencyKey, fatal);
                        return fatal;
                    }
                    previous = ToolResult.ok(payload);
                    applied.put(idempotencyKey, previous);
                }

                // 动作已经发生,但调用方拿到的是一句"失败"或一片沉默
                if (mode == FaultMode.FAIL_AFTER || mode == FaultMode.TIMEOUT_AFTER
                        || mode == FaultMode.COMPENSATION_FAIL) {
                    return FaultPlan.applyShallow(mode);
                }
                return previous;
            }
        };
    }

    private static String orderId(Map<String, Object> args) {
        return String.valueOf(args.get("orderId"));
    }

    private static String sagaOf(Map<String, Object> args) {
        return String.valueOf(args.get("_key")).split(":")[0];
    }

    private static BigDecimal amount(Map<String, Object> args) {
        Object raw = args.get("amount");
        if (raw == null) {
            throw new IllegalStateException("缺少 amount");
        }
        return new BigDecimal(String.valueOf(raw)).setScale(2, java.math.RoundingMode.HALF_UP);
    }
}
