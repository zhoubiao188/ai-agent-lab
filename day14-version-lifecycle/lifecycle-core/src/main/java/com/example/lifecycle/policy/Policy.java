package com.example.lifecycle.policy;

/**
 * 一个版本生命周期策略。九个字段,对应现实里的九个旋钮:
 *
 * <p><b>idleTtlHours</b> —— 会话空闲多久就从 Redis 过期(0 = 不过期)。<br>
 * <b>maxLifetimeHours</b> —— 会话活多久必须搬一次家(0 = 不设上限)。<br>
 * <b>migration / lazy</b> —— 搬家时硬切还是留检查点;到期就搬(立即,后台预热)
 * 还是等下一个回合才搬(惰性,不白搬)。<br>
 * <b>gc / graceHours / rollbackHours / leaseHours</b> —— 一个版本什么时候算死:
 * 回收开关、引用归零后的宽限期、新版本发布后的回滚保护窗口、会话租约时长(0 = 不过期)。
 */
public record Policy(
        String name,
        int idleTtlHours,
        int maxLifetimeHours,
        MigrationMode migration,
        boolean lazy,
        boolean gc,
        int graceHours,
        int rollbackHours,
        int leaseHours) {

    public String migrationLabel() {
        MigrationMode m = migration;
        if (maxLifetimeHours <= 0 && leaseHours <= 0) {
            return "-";
        }
        return (lazy ? "惰性" : "立即") + "·" + m.label();
    }

    public static Policy none() {
        return new Policy("P0 不回收 · 不设寿命", 0, 0, MigrationMode.HARD, true, false, 24, 24, 0);
    }

    public static Policy idleTtl(String name, int ttlHours) {
        return new Policy(name, ttlHours, 0, MigrationMode.HARD, true, true, 24, 24, 0);
    }

    public static Policy maxLife(String name, int hours, MigrationMode mode, boolean lazy) {
        return new Policy(name, 0, hours, mode, lazy, true, 24, 24, 0);
    }

    public static Policy lease(String name, int leaseHours) {
        return new Policy(name, 0, 0, MigrationMode.HARD, true, true, 0, 24, leaseHours);
    }
}
