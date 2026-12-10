package com.example.life.life;

/**
 * 抢键的结果。五种,少一种就会有一个场景写错分支。
 */
public sealed interface Claim {

    /** 抢到了,去执行。 */
    record Granted(String key) implements Claim {
    }

    /**
     * 重放。
     *
     * <p>`fromArchive` 为 true 时,`body` 是 null:冷表里没有原始响应体,
     * 只剩响应码和资源 ID。这不是缺陷,是**清醒的取舍**——
     * 热表存 24 小时的完整响应,冷表存 90 天的"结论 + 指针",再往后只剩账本里的钱。
     */
    record Replayed(int code, String body, String resourceId, boolean fromArchive) implements Claim {
    }

    /** 同键正在执行。返回 409,让客户端等一会儿再重试,而不是排队阻塞。 */
    record InFlight(long ageMillis) implements Claim {
    }

    /** 同键不同体。客户端 bug 或者攻击,一律 422,绝不能拿旧结果糊过去。 */
    record Mismatch(String storedHash) implements Claim {
    }
}
