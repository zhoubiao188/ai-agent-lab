package com.example.life.retention;

/**
 * 保留策略。全文最重要的一个类:它把「键活多久」从一个拍脑袋的常量,
 * 变成一个可以被人 review、被监控、被算出来的**参数**。
 *
 * <p>三个字段各自回答一个问题:
 *
 * <p>1、`hotTtlMillis` —— 多久之内的重试,我要**给你和第一次一模一样的响应**?
 * <p>2、`onExpiry` —— 热记录到期后,是**归档**还是**直接删**?
 * <p>3、`archiveTtlMillis` —— 归档之后,我还能认出这个键多久?0 表示永久。
 *
 * <p>这三件事必须分开配。把它们揉成一个 "TTL=24h" 就是把
 * 「响应完整度」「事实留存」「存储成本」三笔账记在同一个数字上。
 */
public record RetentionPolicy(
        String name,
        long hotTtlMillis,
        ExpiryAction onExpiry,
        long archiveTtlMillis,
        boolean idempotent
) {

    public enum ExpiryAction {
        /** 直接删。删完这个键在系统里就不存在了 —— 这篇要证明它是错的。 */
        HARD_DELETE,
        /** 先归档成墓碑。原响应体没了,但"这件事发生过"还在。 */
        ARCHIVE
    }

    private static final long HOUR = 3_600_000L;
    private static final long DAY = 86_400_000L;

    /** L1:经典错误答案。一小时 TTL,到点直接删。 */
    public static RetentionPolicy fixedOneHour() {
        return new RetentionPolicy("L1 · 1h 硬删", HOUR, ExpiryAction.HARD_DELETE, 0, true);
    }

    /** L2:更常见的错误答案。24 小时 TTL,到点直接删。 */
    public static RetentionPolicy fixedOneDay() {
        return new RetentionPolicy("L2 · 24h 硬删", DAY, ExpiryAction.HARD_DELETE, 0, true);
    }

    /** L2B:24 小时删键,但业务事实层有唯一约束兜底。 */
    public static RetentionPolicy fixedOneDayWithLedger() {
        return new RetentionPolicy("L3 · 24h 硬删 + 账本唯一", DAY, ExpiryAction.HARD_DELETE, 0, true);
    }

    /** L4:分级保留。热 24h → 冷 90 天 → 之后才真的消失。 */
    public static RetentionPolicy tiered() {
        return new RetentionPolicy("L4 · 24h 热 + 90d 冷", DAY, ExpiryAction.ARCHIVE, 90 * DAY, true);
    }

    /** L4B:分级保留 + 账本唯一。这是本项目的推荐配置。 */
    public static RetentionPolicy tieredWithLedger() {
        return new RetentionPolicy("L5 · 分级 + 账本唯一", DAY, ExpiryAction.ARCHIVE, 90 * DAY, true);
    }

    /** L0:不做幂等,基线。 */
    public static RetentionPolicy none() {
        return new RetentionPolicy("L0 · 无幂等", 0, ExpiryAction.HARD_DELETE, 0, false);
    }

    public boolean archives() {
        return onExpiry == ExpiryAction.ARCHIVE;
    }

    public boolean keepsArchiveForever() {
        return archiveTtlMillis <= 0;
    }

    /** 热记录的死亡时间:写入时就算出来,存进 expires_at。 */
    public long expiresAt(long createdAtMillis) {
        return createdAtMillis + hotTtlMillis;
    }

    /** 归档记录的清理时间;null 表示永不清理。 */
    public Long purgeAt(long archivedAtMillis) {
        if (keepsArchiveForever()) {
            return null;
        }
        return archivedAtMillis + archiveTtlMillis;
    }
}
