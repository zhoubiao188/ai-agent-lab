package com.example.life.engine;

import com.example.life.key.KeyStrategy;
import com.example.life.life.Claim;
import com.example.life.life.IdemStore;
import com.example.life.notify.NotifyService;
import com.example.life.order.BusinessException;
import com.example.life.order.ChargeService;
import com.example.life.order.WorkResult;
import com.example.life.retention.RetentionPolicy;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 生命周期执行器。它只做三件事:抢键、执行、记结果。剩下的全部交给
 * {@link RetentionPolicy} 和 {@link IdemStore}。
 *
 * <p>全篇有一条纪律:**这个类里不允许出现任何 "now - created &gt; TTL" 的判断**。
 * 过期是存储层扫表的事,业务请求路径上不应该有任何时间比较。
 * 一旦在请求路径上判断过期,你就在每个入口复制了一份过期逻辑,
 * 而它们之中一定有一个忘了更新。
 */
public final class LifecycleExecutor {

    private final RetentionPolicy policy;
    private final IdemStore store;
    private final ChargeService charges;
    private final NotifyService notifier;
    private final ObjectMapper json = new ObjectMapper();

    public LifecycleExecutor(RetentionPolicy policy, IdemStore store, ChargeService charges,
                             NotifyService notifier) {
        this.policy = policy;
        this.store = store;
        this.charges = charges;
        this.notifier = notifier;
    }

    public Outcome charge(String idemKey, String orderId, String sku, BigDecimal amount,
                          long nowMillis) {
        return charge(idemKey, requestHash(orderId, sku, amount), orderId, sku, amount, nowMillis);
    }

    /**
     * 指纹由调用方给。为什么要开这个口子:请求指纹描述的是**这一次请求**,
     * 不同键策略对"什么算同一个请求"的回答不同。用它来对比四种键策略,
     * 才不会把"策略差异"和"指纹差异"混在一起。
     */
    public Outcome charge(String idemKey, String requestHash, String orderId, String sku,
                          BigDecimal amount, long nowMillis) {
        String hash = requestHash;
        if (!policy.idempotent()) {
            return execute(null, orderId, sku, amount, nowMillis);
        }

        Claim claim = store.tryClaim(idemKey, hash, nowMillis);
        if (claim instanceof Claim.Granted) {
            return execute(idemKey, orderId, sku, amount, nowMillis);
        }
        if (claim instanceof Claim.Replayed r) {
            // 冷表重放:响应体已经不在了,只还你资源 ID 和"这事做过了"。
            if (r.fromArchive()) {
                Map<String, Object> body = new LinkedHashMap<>();
                body.put("orderId", r.resourceId());
                body.put("replayed", true);
                body.put("durable", true);
                body.put("detail", "原响应体已归档,请按 orderId 查详情");
                // 响应码沿用归档时记下的那个:当时是 200 就是 200,当时是 500 就是 500。
                return new Outcome(r.code(), toJson(body), false, "归档重放");
            }
            return new Outcome(r.code(), r.body(), false, "热表重放");
        }
        if (claim instanceof Claim.InFlight inFlight) {
            return new Outcome(409, "{\"error\":\"request in progress\"}", false, "同键执行中");
        }
        Claim.Mismatch mismatch = (Claim.Mismatch) claim;
        return new Outcome(422, "{\"error\":\"idempotency key reused with different payload\","
                + "\"storedHash\":\"" + mismatch.storedHash() + "\"}", false, "同键不同体");
    }

    private Outcome execute(String key, String orderId, String sku, BigDecimal amount,
                            long nowMillis) {
        WorkResult result;
        try {
            result = charges.charge(orderId, sku, amount, nowMillis);
        } catch (BusinessException e) {
            if (key != null) {
                store.release(key);
            }
            return new Outcome(e.code(), toJson(Map.of("error", e.getMessage())), false, "业务拒绝");
        } catch (RuntimeException e) {
            String body = toJson(Map.of("error", String.valueOf(e.getMessage())));
            if (key != null) {
                store.fail(key, 500, body, nowMillis);
            }
            return new Outcome(500, body, false, "系统故障");
        }

        String body = toJson(result.body());
        if (key != null) {
            store.complete(key, 200, body, orderId, nowMillis);
        }
        if (result.applied()) {
            notifier.paymentSucceeded(orderId, nowMillis);
        }
        return new Outcome(200, body, result.applied(), result.applied() ? "执行" : "已存在");
    }

    public static String requestHash(String orderId, String sku, BigDecimal amount) {
        return KeyStrategy.sha256(orderId + "|" + sku + "|" + amount.stripTrailingZeros().toPlainString());
    }

    private String toJson(Object v) {
        try {
            return json.writeValueAsString(v);
        } catch (JsonProcessingException e) {
            return "{}";
        }
    }

    /**
     * @param applied true = 这次真的让世界变了(钱出去了)。重放、归档重放、业务拒绝都是 false。
     */
    public record Outcome(int code, String body, boolean applied, String note) {
    }
}
