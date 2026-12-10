package com.example.agent.api;

import com.example.life.clock.Clock;
import com.example.life.db.Db;
import com.example.life.engine.LifecycleExecutor;
import com.example.life.life.IdemStore;
import com.example.life.life.JdbcIdemStore;
import com.example.life.notify.NotifyService;
import com.example.life.order.ChargeService;
import com.example.life.order.PaymentGateway;
import com.example.life.retention.RetentionPolicy;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 演示用的单例服务。时间是一个可以被 API 推进的变量 ——
 * 这是让"过期"这件事能被看见的唯一办法。
 */
@Service
public class DemoService {

    private final Db db;
    private final AtomicLong offset = new AtomicLong(0);
    private final RetentionPolicy policy = RetentionPolicy.tieredWithLedger();
    private final IdemStore store;
    private final PaymentGateway gateway;
    private final ChargeService charges;
    private final NotifyService notifier;
    private final LifecycleExecutor executor;
    private final Clock base = Clock.system();

    public DemoService() {
        this.db = Db.inMemory("demo-" + System.nanoTime(), true);
        this.store = new JdbcIdemStore(db, policy);
        this.gateway = new PaymentGateway(db, true);
        this.charges = new ChargeService(db, gateway);
        this.notifier = new NotifyService(db);
        this.executor = new LifecycleExecutor(policy, store, charges, notifier);
    }

    public long now() {
        return base.nowMillis() + offset.get();
    }

    public LifecycleExecutor.Outcome charge(String key, String orderId, String sku, String amount) {
        return executor.charge(key, orderId, sku, new BigDecimal(amount), now());
    }

    public void createOrder(String orderId, String sku, String amount) {
        charges.createOrder(orderId, sku, new BigDecimal(amount), now());
    }

    /** 把时钟往前推,然后跑一次清扫。前端的"时间旅行"按钮就是它。 */
    public Map<String, Object> advance(long millis) {
        offset.addAndGet(millis);
        var swept = store.sweep(now());
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("now", now());
        m.put("advancedMillis", millis);
        m.put("archived", swept.archived());
        m.put("purgedHot", swept.purgedHot());
        m.put("purgedArchive", swept.purgedArchive());
        m.put("reclaimedInflight", swept.reclaimedInflight());
        return m;
    }

    public Map<String, Object> state() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("policy", policy.name());
        m.put("hotTtlHours", policy.hotTtlMillis() / 3_600_000L);
        m.put("archiveDays", policy.archiveTtlMillis() / 86_400_000L);
        m.put("onExpiry", policy.onExpiry().name());
        m.put("hotRows", store.hotRows());
        m.put("archiveRows", store.archiveRows());
        m.put("now", now());
        return m;
    }

    public Map<String, Object> ledger(String orderId) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("orderId", orderId);
        m.put("status", charges.statusOf(orderId));
        m.put("chargeRows", gateway.chargeRows(orderId));
        m.put("chargedAmount", gateway.chargedAmount(orderId));
        m.put("notifyCount", notifier.countFor(orderId));
        return m;
    }

    public RetentionPolicy policy() {
        return policy;
    }
}
