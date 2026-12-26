package com.example.reconcile.engine;

import com.example.reconcile.domain.Drift;
import com.example.reconcile.domain.Outcome;
import com.example.reconcile.domain.Scenario;
import com.example.reconcile.domain.Strategy;
import com.example.reconcile.handoff.HandoffManifest;
import com.example.reconcile.handoff.PendingOp;
import com.example.reconcile.provider.Charge;
import com.example.reconcile.provider.ProviderLedger;
import com.example.reconcile.util.Rng;

import java.util.ArrayList;
import java.util.List;

/**
 * 一次跨版本迁移的对账执行器:给定地面的在途状态(场景)和配置(策略),
 * 跑完"迁移 → 认领 → 对账 → 重放/适配/排空 → 回写",返回那笔调用最后在支付通道里
 * 落成了几笔、多少钱。
 *
 * <p>模拟的两个细节:
 * <ul>
 *   <li>查询超时按事件独立抽样(同一颗种子,策略之间一致),超时后按
 *       {@link QueryPolicy} 显式表态;</li>
 *   <li>同一份移交被消费多次(S7)时,先让所有恢复者各自做完"决定",再各自"执行" ——
 *       真实的竞态窗口是 check-then-act 之间,顺序模拟必须先决定再执行才能复现。</li>
 * </ul>
 */
public final class ReconcileEngine {

    public static final String KEY_PREFIX = "pay-v1:";
    public static final String V2_INTENT_PREFIX = "v2-intent:";
    public static final String CONTRACT_FP = "fp-v1";

    public record EventResult(Scenario scenario, Strategy strategy, Outcome outcome, int charges,
                              long totalCents, List<String> trace, HandoffManifest manifest) {
        public String summary() {
            return strategy.code() + " × " + scenario.name() + "(" + scenario.label() + ") → "
                    + outcome.label() + "(扣款 " + charges + " 笔 / " + totalCents + " 分)";
        }
    }

    private enum Lookup { FOUND, NOT_FOUND, SKIP_SILENT, HOLD, FALLBACK_SAME_KEY }

    private enum Kind {
        DONE_SKIP, SILENT_SKIP, HOLD, STUCK, EXECUTE_INTENT_V2, EXECUTE_RAW_V2, EXECUTE_ADAPTED_V2, EXECUTE_DRAIN
    }

    private record Plan(Kind kind, String note) {
    }

    public EventResult run(Scenario sc, Strategy st) {
        return run(sc, st, 0.0, 0L, QueryPolicy.P3_RETRY_HOLD);
    }

    public EventResult run(Scenario sc, Strategy st, double timeoutRate, long seed, QueryPolicy qp) {
        ProviderLedger ledger = new ProviderLedger();
        List<String> trace = new ArrayList<>();
        String opId = "op-" + sc.name().toLowerCase();
        String key = KEY_PREFIX + opId;
        String orderId = "O-" + sc.name().toLowerCase();

        if (sc.applied()) {
            ledger.seedApplied(orderId, sc.amountCents(), sc.idemCapable() ? key : null, "v1");
            trace.add("地面真相:v1 已经扣过 " + sc.amountCents() + " 分,幂等键 " + key);
        } else {
            trace.add("地面真相:v1 没有扣款成功,幂等键 " + key + " 在通道账本里查不到");
        }

        // 交班单:哪些东西能过版本边界,取决于配置
        List<PendingOp> ops = new ArrayList<>();
        if (sc.recordPresent() && st.atLeast(Strategy.C1_MANIFEST)) {
            ops.add(new PendingOp(opId, sc.tool(), orderId, sc.amountCents(),
                    sc.idemCapable() ? key : null, "DISPATCHED", CONTRACT_FP));
        }
        List<String> touched = st.atLeast(Strategy.C2_LOOKUP) ? List.of(orderId) : List.of();
        HandoffManifest manifest = new HandoffManifest("sess-" + opId, 1, 2, 1, List.copyOf(ops),
                List.copyOf(touched), CONTRACT_FP);
        trace.add("交班单:在途 " + ops.size() + " 条,资源水线 " + touched.size() + " 个,契约 " + CONTRACT_FP
                + ",摘要 " + manifest.digest().substring(0, 10));

        if (st == Strategy.C0_SUMMARY) {
            trace.add("C0 摘要直搬:新版本看不到在途清单,只看到摘要里的「支付处理中」");
            Plan p = planIntent(sc, trace);
            trace.add("C0 决策 → " + describe(p));
            execute(p, sc, st, ledger, orderId, key, trace, 0);
            return finish(sc, st, ledger, orderId, List.of(p), trace, manifest);
        }

        // C1..C4:一个或多个恢复者消费同一份移交
        int n = sc.resumes();
        int allowed = n;
        if (st == Strategy.C4_FENCED && n > 1) {
            allowed = 1;
            trace.add("C4 栅栏:会话槽位 epoch=1 只放一个恢复者进去,第 2 个恢复者拿旧 epoch → 409 fenced");
        }

        // 决策阶段:所有恢复者先各自看账本、各自决定(这时还没有任何执行)
        List<Plan> plans = new ArrayList<>();
        for (int i = 0; i < allowed; i++) {
            if (n > 1) {
                trace.add("恢复者 #" + (i + 1) + " 开始对账");
            }
            plans.add(decide(sc, st, ledger, ops, orderId, key, timeoutRate, seed, qp, trace, i));
        }
        // 执行阶段
        for (int i = 0; i < plans.size(); i++) {
            Plan p = plans.get(i);
            trace.add((n > 1 ? "恢复者 #" + (i + 1) + " " : "") + "执行 → " + describe(p));
            execute(p, sc, st, ledger, orderId, key, trace, i);
        }
        return finish(sc, st, ledger, orderId, plans, trace, manifest);
    }

    private Plan decide(Scenario sc, Strategy st, ProviderLedger ledger, List<PendingOp> ops,
                        String orderId, String key, double q, long seed, QueryPolicy qp,
                        List<String> trace, int resumeIdx) {
        boolean hasPending = !ops.isEmpty();

        if (hasPending) {
            if (st.atLeast(Strategy.C2_LOOKUP)) {
                boolean keyed = sc.idemCapable() && ops.get(0).originalKey() != null;
                Lookup lu = lookup(keyed, key, orderId, ledger, q, seed, sc, resumeIdx, qp, trace);
                if (lu == Lookup.FOUND) {
                    trace.add("  → 账本说 APPLIED:这笔已经扣过了,只回写台账,不重放");
                    return new Plan(Kind.DONE_SKIP, "回写已完成,不重放");
                }
                if (lu == Lookup.SKIP_SILENT) {
                    trace.add("  → 超时被当成「已执行」:跳过不重放,若其实没执行就是静默丢单");
                    return new Plan(Kind.SILENT_SKIP, "当作已执行跳过");
                }
                if (lu == Lookup.HOLD) {
                    trace.add("  → 状态 UNKNOWN:冻结会话,等账本可查再判");
                    return new Plan(Kind.HOLD, "挂起等重查");
                }
                if (lu == Lookup.FALLBACK_SAME_KEY) {
                    trace.add("  → 同键兜底:带原始键重放,命中原扣款就返回旧结果,没命中才真扣");
                    return executeFor(sc, st, trace);
                }
                trace.add("  → 账本说 NOT_APPLIED:可以安全地往 v2 放");
            } else {
                trace.add("  盲重放:不查账,直接把原参数与原始幂等键打到 v2");
            }
            return executeFor(sc, st, trace);
        }

        // 没有在途清单(台账记录丢了)。C2+ 还有资源水线可以按业务单号回查
        if (st.atLeast(Strategy.C2_LOOKUP)) {
            Lookup lu = lookup(false, key, orderId, ledger, q, seed, sc, resumeIdx, qp, trace);
            if (lu == Lookup.FOUND) {
                trace.add("  → 资源水线回查命中:这张单已经扣过款,摘要里那句「处理中」是旧闻");
                return new Plan(Kind.DONE_SKIP, "资源水线命中,不再重试");
            }
            if (lu == Lookup.SKIP_SILENT) {
                trace.add("  → 资源水线回查超时被当成「已执行」:跳过不重放");
                return new Plan(Kind.SILENT_SKIP, "当作已执行跳过");
            }
            if (lu == Lookup.HOLD) {
                trace.add("  → 资源水线回查超时,状态 UNKNOWN:挂起");
                return new Plan(Kind.HOLD, "挂起等重查");
            }
            trace.add("  → 资源水线查无扣款:按摘要重试意图");
        }
        return planIntent(sc, trace);
    }

    /** 该把这笔在途调用往哪儿放:原样打 v2、走适配器、走旧契约排空,还是放不出去。 */
    private Plan executeFor(Scenario sc, Strategy st, List<String> trace) {
        if (sc.drift() == Drift.REMOVED) {
            if (st.atLeast(Strategy.C3_ADAPTER)) {
                trace.add("  → v2 已没有 " + sc.tool() + ":路由到遗留排空通道,按 v1 契约快照执行");
                return new Plan(Kind.EXECUTE_DRAIN, "旧契约排空通道");
            }
            trace.add("  → v2 已没有 " + sc.tool() + ",也没有排空通道:卡住");
            return new Plan(Kind.STUCK, "工具不存在");
        }
        if (sc.drift() == Drift.UNIT) {
            if (st.atLeast(Strategy.C3_ADAPTER)) {
                trace.add("  → 契约指纹不一致(单位 分→元):适配器换算 1200 分 = 12.00 元");
                return new Plan(Kind.EXECUTE_ADAPTED_V2, "适配器 分→元");
            }
            trace.add("  → 不换算,把 v1 的 1200 原样交给 v2 的 amount(元)");
            return new Plan(Kind.EXECUTE_RAW_V2, "原样交给 v2");
        }
        return new Plan(Kind.EXECUTE_RAW_V2, "原样交给 v2");
    }

    /** 摘要驱动的意图重试:不知道原键,只能现造一个新键(和 v1 的老账对不上)。 */
    private Plan planIntent(Scenario sc, List<String> trace) {
        if (sc.drift() == Drift.REMOVED) {
            trace.add("  → v2 已经没有 " + sc.tool() + ",按摘要重试也没门:卡住");
            return new Plan(Kind.STUCK, "工具不存在");
        }
        if (sc.drift() == Drift.UNIT) {
            trace.add("  → 摘要里只有业务参数 1200,新版本按元解释");
            return new Plan(Kind.EXECUTE_INTENT_V2, "新键重试意图(1200 被当成元)");
        }
        return new Plan(Kind.EXECUTE_INTENT_V2, "新键重试意图");
    }

    /**
     * 带超时态度的账本查询。
     *
     * <p>键查不到时降级为按业务单号查(有些老接口发出去的请求没带回键)。
     */
    private Lookup lookup(boolean keyed, String key, String orderId, ProviderLedger ledger,
                          double q, long seed, Scenario sc, int resumeIdx, QueryPolicy qp,
                          List<String> trace) {
        boolean timedOut = timeout(q, seed, sc, resumeIdx, 0);
        int attempt = 1;
        if (timedOut && qp.retries()) {
            while (timedOut && attempt < 3) {
                timedOut = timeout(q, seed, sc, resumeIdx, attempt);
                attempt++;
            }
        }
        if (!timedOut) {
            boolean found = keyed ? ledger.lookupByKey(key) != null : !ledger.lookupByOrder(orderId).isEmpty();
            trace.add("  查账(第 " + attempt + " 次,按" + (keyed ? "幂等键" : "业务单号") + "):"
                    + (found ? "APPLIED" : "NOT_APPLIED"));
            return found ? Lookup.FOUND : Lookup.NOT_FOUND;
        }
        trace.add("  查账超时(" + attempt + " 次都没回来),按 " + qp.code() + " 表态");
        return switch (qp) {
            case P0_TIMEOUT_AS_NOT_APPLIED -> Lookup.NOT_FOUND;
            case P1_TIMEOUT_AS_APPLIED -> Lookup.SKIP_SILENT;
            case P2_HOLD, P3_RETRY_HOLD -> Lookup.HOLD;
            case P4_RETRY_SAME_KEY -> keyed ? Lookup.FALLBACK_SAME_KEY : Lookup.HOLD;
        };
    }

    private boolean timeout(double q, long seed, Scenario sc, int resumeIdx, int attempt) {
        if (q <= 0) {
            return false;
        }
        return Rng.of(seed, 17L, sc.ordinal(), resumeIdx, attempt) < q;
    }

    private void execute(Plan p, Scenario sc, Strategy st, ProviderLedger ledger,
                         String orderId, String key, List<String> trace, int resumeIdx) {
        long cents = sc.amountCents();
        switch (p.kind()) {
            case EXECUTE_INTENT_V2 -> {
                String fresh = V2_INTENT_PREFIX + sc.name().toLowerCase() + ":" + resumeIdx;
                long amt = sc.drift() == Drift.UNIT ? cents * 100 : cents;
                Charge c = ledger.charge(orderId, amt, fresh, true, "v2");
                trace.add("    扣款 " + c.amountCents() + " 分,键 " + fresh + " → " + c.chargeId());
            }
            case EXECUTE_RAW_V2 -> {
                long amt = sc.drift() == Drift.UNIT ? cents * 100 : cents;
                Charge c = ledger.charge(orderId, amt, key, sc.idemCapable(), "v2");
                trace.add("    v2 扣款 " + c.amountCents() + " 分,键 " + key + " → " + c.chargeId());
            }
            case EXECUTE_ADAPTED_V2 -> {
                long yuan = cents / 100;
                if (cents % 100 != 0 || yuan <= 0) {
                    trace.add("    适配器拒绝:1200 分不能整除成元,挂起");
                    return;
                }
                Charge c = ledger.charge(orderId, yuan * 100, key, sc.idemCapable(), "v2");
                trace.add("    适配器 1200 分 → " + yuan + ".00 元 → v2 扣款 " + c.amountCents()
                        + " 分,键 " + key + " → " + c.chargeId());
            }
            case EXECUTE_DRAIN -> {
                Charge c = ledger.charge(orderId, cents, key, sc.idemCapable(), "drain-v1");
                trace.add("    排空通道按 v1 契约扣款 " + c.amountCents() + " 分"
                        + (sc.idemCapable() ? ",键 " + key : "(老接口无幂等键)") + " → " + c.chargeId());
            }
            case DONE_SKIP, SILENT_SKIP, HOLD, STUCK -> {
                // 不产生扣款
            }
        }
    }

    private EventResult finish(Scenario sc, Strategy st, ProviderLedger ledger, String orderId,
                               List<Plan> plans, List<String> trace, HandoffManifest manifest) {
        List<Charge> cs = ledger.lookupByOrder(orderId);
        long total = cs.stream().mapToLong(Charge::amountCents).sum();
        Outcome outcome;
        if (plans.stream().anyMatch(p -> p.kind() == Kind.HOLD)) {
            outcome = Outcome.STUCK;
        } else if (cs.isEmpty()) {
            boolean silent = plans.stream().anyMatch(p -> p.kind() == Kind.SILENT_SKIP);
            outcome = silent ? Outcome.SILENT_LOSS : Outcome.STUCK;
        } else if (cs.size() >= 2) {
            outcome = Outcome.DUPLICATE;
        } else {
            outcome = cs.get(0).amountCents() == sc.amountCents() ? Outcome.OK : Outcome.WRONG_AMOUNT;
        }
        trace.add("结局:通道账本里这张单共 " + cs.size() + " 笔 / " + total + " 分 → " + outcome.label());
        return new EventResult(sc, st, outcome, cs.size(), total, List.copyOf(trace), manifest);
    }

    private static String describe(Plan p) {
        return switch (p.kind()) {
            case DONE_SKIP -> "回写完成(不重放)";
            case SILENT_SKIP -> "跳过(当作已执行)";
            case HOLD -> "挂起(UNKNOWN)";
            case STUCK -> "卡住";
            case EXECUTE_INTENT_V2 -> "新键重试意图";
            case EXECUTE_RAW_V2 -> "原键原样打向 v2";
            case EXECUTE_ADAPTED_V2 -> "适配器换算后打向 v2";
            case EXECUTE_DRAIN -> "交给遗留排空通道";
        };
    }
}
