package com.example.idem.engine;

import com.example.idem.idem.Claim;
import com.example.idem.idem.IdemStore;
import com.example.idem.notify.NotifyService;
import com.example.idem.order.BusinessException;
import com.example.idem.order.ChargeService;
import com.example.idem.order.WorkResult;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.Map;
import java.util.function.Supplier;

/**
 * 幂等执行器。把「抢键 → 执行业务 → 落结果 → 发通知」串起来,
 * 并决定每一种 Claim 变成哪个响应码。
 *
 * <p>两个容易写错的地方:
 *
 * <p>**一是错误分类。** 业务拒绝(4xx)要释放键,让用户改完再来;系统故障(5xx)要留着键,
 * 让重试直接退回同一个错误。两者都"记一笔失败"或都"删掉记录",前者让用户永远重试不了,
 * 后者让一个已经超时的请求被重放成第二次扣款。
 *
 * <p>**二是通知的位置。** 按"响应成功就发"写,12 个并发请求会发 12 条;
 * 按"真的做了才发"写,只有 1 条。分界线是 `WorkResult.applied`,而它只能来自条件更新。
 */
public final class IdempotentExecutor {

    /** 撞上"对方正在执行"时最多等多久。不能大,等得越久连接池越像停车场。 */
    private static final long WAIT_MILLIS = 500;

    private final ExecutorMode mode;
    private final IdemStore store;
    private final ChargeService charge;
    private final NotifyService notifier;
    private final ObjectMapper json = new ObjectMapper();

    public IdempotentExecutor(ExecutorMode mode, IdemStore store, ChargeService charge,
                              NotifyService notifier) {
        this.mode = mode;
        this.store = store;
        this.charge = charge;
        this.notifier = notifier;
    }

    public IdemOutcome charge(String idemKey, String orderId, String amount) {
        IdemOutcome outcome = run(idemKey, requestHash(orderId, amount),
                () -> charge.charge(orderId, mode.stateMachine()));
        return outcome;
    }

    public IdemOutcome run(String idemKey, String requestHash, Supplier<WorkResult> work) {
        if (!mode.idempotent()) {
            try {
                return apply(work.get(), null, null);
            } catch (BusinessException e) {
                return new IdemOutcome(e.code(), errorBody(e), false, e.getMessage());
            }
        }

        Claim claim = store.tryClaimAndWait(idemKey, requestHash, WAIT_MILLIS);
        if (claim instanceof Claim.Granted) {
            return executeAndRecord(idemKey, work);
        }
        if (claim instanceof Claim.Replayed replayed) {
            // 重放:响应 200,但不是"我做的",所以不发通知
            return new IdemOutcome(replayed.code(), replayed.body(), true, "重放已存结果");
        }
        if (claim instanceof Claim.InFlight inFlight) {
            return new IdemOutcome(409,
                    "{\"error\":\"request in progress\",\"ageMillis\":"
                            + inFlight.ageMillis() + "}", false, "同键请求正在执行");
        }
        Claim.Mismatch mismatch = (Claim.Mismatch) claim;
        return new IdemOutcome(422,
                "{\"error\":\"idempotency key reused with different payload\",\"stored\":\""
                        + mismatch.storedHash() + "\"}", false, "同键不同体");
    }

    private IdemOutcome executeAndRecord(String key, Supplier<WorkResult> work) {
        WorkResult result;
        try {
            result = work.get();
        } catch (BusinessException e) {
            // 4xx:事情没做,把键放掉,允许用户修正参数后重试
            store.release(key);
            return new IdemOutcome(e.code(), errorBody(e), false, e.getMessage());
        } catch (RuntimeException e) {
            String body = errorBody(e);
            store.fail(key, 500, body);
            return new IdemOutcome(500, body, false, e.getClass().getSimpleName());
        }

        String body = toJson(result.body());
        store.complete(key, 200, body);
        return apply(result, key, body);
    }

    /** 只在这一个地方决定"要不要发通知"。 */
    private IdemOutcome apply(WorkResult result, String key, String body) {
        if (result.applied()) {
            notifier.paymentSucceeded(String.valueOf(result.body().get("orderId")));
        }
        return new IdemOutcome(200, body == null ? toJson(result.body()) : body, false, "");
    }

    private String errorBody(RuntimeException e) {
        return toJson(Map.of("error", e.getMessage() == null ? e.getClass().getSimpleName()
                : e.getMessage()));
    }

    private String toJson(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            return "{}";
        }
    }

    /** 请求指纹:同一个键必须对应同一个请求体,否则就是客户端 bug。 */
    public static String requestHash(String orderId, String amount) {
        return Sha256.of(orderId + "|" + amount);
    }

    public ExecutorMode mode() {
        return mode;
    }

    public IdemStore store() {
        return store;
    }
}
