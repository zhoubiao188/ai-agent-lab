package com.example.life.life;

/**
 * 热记录。注意它带 `expiresAt`:死期是**写入时算好的**,
 * 不是扫表时拍脑袋决定的。这一个小设计让后面所有评测都可解释:
 * 每次写入用哪个策略,决定了这条记录能活多久。
 */
public record IdemRecord(
        String key,
        String requestHash,
        IdemState state,
        int responseCode,
        String responseBody,
        String resourceId,
        long updatedAtMillis,
        long expiresAtMillis
) {
}
