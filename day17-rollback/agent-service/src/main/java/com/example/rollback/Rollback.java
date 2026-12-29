package com.example.rollback;

import java.util.List;

public final class Rollback {
    private Rollback() {}

    public enum Stage { OPEN, SEALED, CLOSED, PURGED }
    public enum Effect { NONE, IN_FLIGHT, UNKNOWN, APPLIED }
    public enum Action { SWITCH, REOPEN_FIRST, RECONCILE, KEEP_V2, REPAIR_FORWARD }

    // Minutes since rollout. All deadlines are exclusive.
    public record Session(String id, String description, int snapshotUntil, int adapterUntil,
                          boolean readable, Effect effect) {}
    public record Decision(String id, String description, Action action, int deadline,
                           int finishAt, String reason) {}
    public record Report(int minute, Stage stage, int eligible, List<Decision> rows) {}

    static final int CLOSE_AT = 45;
    static final List<Session> CASES = List.of(
            new Session("A", "只读查单", 60, 60, true, Effect.NONE),
            new Session("B", "旧快照即将过期", 30, 60, true, Effect.NONE),
            new Session("C", "金额转换器即将下线", 60, 26, true, Effect.NONE),
            new Session("D", "分账退款，v1 缺字段", 60, 60, false, Effect.NONE),
            new Session("E", "退款请求已发出", 60, 60, true, Effect.IN_FLIGHT),
            new Session("F", "通道响应超时", 60, 60, true, Effect.UNKNOWN),
            new Session("G", "退款成功，v1 看不到回执", 60, 60, true, Effect.APPLIED)
    );

    static Stage stageAt(int minute) {
        if (minute < 20) return Stage.OPEN;
        if (minute < CLOSE_AT) return Stage.SEALED;
        if (minute < 90) return Stage.CLOSED;
        return Stage.PURGED;
    }

    public static Decision decide(Session session, int minute) {
        Stage stage = stageAt(minute);
        int deadline = Math.min(CLOSE_AT, Math.min(session.snapshotUntil(), session.adapterUntil()));
        // Before sealing, a switch can still straddle the seal boundary.
        boolean reopen = stage == Stage.SEALED || (stage == Stage.OPEN && minute + 2 >= 20);
        int finishAt = minute + 2 + (reopen ? 5 : 0);
        Action action;
        String reason;
        if (session.effect() == Effect.IN_FLIGHT || session.effect() == Effect.UNKNOWN) {
            action = Action.RECONCILE;
            reason = "按原业务单号查通道，暂停重发";
        } else if (session.effect() == Effect.APPLIED || !session.readable()) {
            action = Action.KEEP_V2;
            reason = "保留新版状态，由兼容处理器接管";
        } else if (stage == Stage.PURGED || stage == Stage.CLOSED) {
            action = Action.REPAIR_FORWARD;
            reason = stage == Stage.CLOSED ? "仅剩墓碑，修复新版" : "旧版已清理，修复新版";
        } else if (finishAt >= deadline) {
            action = Action.REPAIR_FORWARD;
            reason = "预计完成时已越过或触及截止点";
        } else if (reopen) {
            action = Action.REOPEN_FIRST;
            reason = "先恢复准入并验证，再重新检查";
        } else {
            action = Action.SWITCH;
            reason = "可尝试原子切换";
        }
        return new Decision(session.id(), session.description(), action, deadline, finishAt, reason);
    }

    public static Report preview(int minute) {
        if (minute < 0 || minute > 120) {
            throw new IllegalArgumentException("minute must be between 0 and 120");
        }
        var rows = CASES.stream().map(session -> decide(session, minute)).toList();
        int eligible = (int) rows.stream()
                .filter(row -> row.action() == Action.SWITCH || row.action() == Action.REOPEN_FIRST)
                .count();
        return new Report(minute, stageAt(minute), eligible, rows);
    }
}
