package com.example.reconcile.provider;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 支付通道账本(模拟)。
 *
 * <p>两个关键事实:
 * <ul>
 *   <li><b>幂等键是全局的</b>:v1 和 v2 调的是同一个支付通道,键空间共用。
 *       所以"带原键重放"本身是安全的 —— 迁移真正缺的是"敢不敢直接重放"。</li>
 *   <li><b>不是所有工具都支持幂等键</b>:老发券接口只能按业务单号查"发过没有",
 *       查询和执行之间有竞态窗口,这时只有互斥(单写栅栏)能兜底。</li>
 * </ul>
 */
public class ProviderLedger {

    private final Map<String, Charge> byKey = new LinkedHashMap<>();
    private final Map<String, List<Charge>> byOrder = new LinkedHashMap<>();
    private final List<Charge> all = new ArrayList<>();
    private int seq;

    /** 迁移之前已经发生过的扣款,直接记进账本。 */
    public Charge seedApplied(String orderId, long amountCents, String key, String channel) {
        Charge c = new Charge("ch_" + (++seq), orderId, amountCents, key, channel);
        all.add(c);
        byOrder.computeIfAbsent(orderId, k -> new ArrayList<>()).add(c);
        if (key != null) {
            byKey.put(key, c);
        }
        return c;
    }

    /**
     * 发起一笔扣款。
     *
     * @param idemCapable 通道/接口是否支持幂等键;false 时 key 被忽略(老接口)
     * @return 新扣款,或同键命中的旧扣款(没有新扣)
     */
    public Charge charge(String orderId, long amountCents, String key, boolean idemCapable, String channel) {
        if (idemCapable && key != null) {
            Charge hit = byKey.get(key);
            if (hit != null) {
                return hit;
            }
        }
        Charge c = new Charge("ch_" + (++seq), orderId, amountCents, idemCapable ? key : null, channel);
        all.add(c);
        byOrder.computeIfAbsent(orderId, k -> new ArrayList<>()).add(c);
        if (idemCapable && key != null) {
            byKey.put(key, c);
        }
        return c;
    }

    public Charge lookupByKey(String key) {
        return byKey.get(key);
    }

    public List<Charge> lookupByOrder(String orderId) {
        return byOrder.getOrDefault(orderId, List.of());
    }

    public List<Charge> all() {
        return List.copyOf(all);
    }

    public long totalCents() {
        return all.stream().mapToLong(Charge::amountCents).sum();
    }
}
