package com.example.idem.idem;

/**
 * 把一条已存在的记录翻译成"这次请求该怎么回应"。
 *
 * <p>抽出来是因为这段判断在两个地方要用:抢占失败时,和等待在途请求结束后。
 * 两处写两遍,早晚会不一致 —— 而不一致的表现是"重试有时返回结果、有时返回 409",
 * 这种 bug 极难复现。
 */
public final class Claims {

    private Claims() {
    }

    public static Claim classify(IdemRecord record, String requestHash, boolean persistResult) {
        if (!record.requestHash().equals(requestHash)) {
            return new Claim.Mismatch(record.requestHash());
        }
        return switch (record.state()) {
            case COMPLETED -> persistResult
                    ? new Claim.Replayed(record.responseCode(), record.responseBody())
                    // 不存结果的实现只能说"重复了",给不出第一次的答案。
                    // 于是客户端看到 409,以为失败,用户又点了一次。
                    : new Claim.Replayed(409, "{\"error\":\"duplicate request\"}");
            case FAILED -> new Claim.Replayed(record.responseCode(), record.responseBody());
            case IN_PROGRESS -> new Claim.InFlight(
                    System.currentTimeMillis() - record.updatedAtMillis());
        };
    }

    public static boolean inProgress(Claim claim) {
        return claim instanceof Claim.InFlight;
    }
}
