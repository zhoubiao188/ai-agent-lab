package com.example.idem.idem;

/**
 * 抢占幂等键的结果。四种,不是两种。
 *
 * <p>「抢到了 / 没抢到」这种二分法会丢掉两个最重要的信息:
 * 没抢到的那个是**已经做完了**(可以直接返回结果),还是**正在做**(必须让客户端等一下);
 * 以及,这个键对应的请求体到底是不是同一个(**同键不同体是客户端 bug,不能静默返回旧结果**)。
 */
public sealed interface Claim {

    /** 抢到了,你是第一个,去执行业务。 */
    record Granted(String key) implements Claim {
    }

    /** 已经执行完毕,直接返回第一次存下的响应。这才是幂等。 */
    record Replayed(int code, String body) implements Claim {
    }

    /** 别人正在执行。不要等 —— 等着等着连接池就满了。让客户端带同一个键重试。 */
    record InFlight(long ageMillis) implements Claim {
    }

    /** 同一个键,不同的请求体。必须报错,否则你会在用户改了金额之后返回旧的 299。 */
    record Mismatch(String storedHash) implements Claim {
    }
}
