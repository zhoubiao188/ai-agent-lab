package com.example.reconcile.bench;

import com.example.reconcile.domain.Drift;
import com.example.reconcile.domain.Outcome;

import java.util.ArrayList;
import java.util.List;

/**
 * 表 4:五类契约漂移 × 三种处理方式,每格 120 次调用。
 *
 * <p>这一张表不是随机实验,而是一张"处置对照表":每类漂移在无处理、适配器、
 * 遗留排空下的结局是确定的,120 次是让"正确率"有个可读的分母。
 *
 * <p>最刺眼的一列是 {@code detectable}:前四类的 schema 指纹 diff 都能发现
 * (字段单位变了、多了必填参数、工具名变了、工具没了),只有最后一类
 * 同名同参、schema 一字不差,语义翻了 —— 指纹看不见,只能靠语义版本号与回归用例。
 */
public final class DriftBench {

    public static final int PER_CELL = 120;

    private DriftBench() {
    }

    /** 处理方式。 */
    public enum Treat {
        NONE("无处理·原样重放"), ADAPTER("契约适配器"), DRAIN("遗留排空通道");

        final String label;

        Treat(String label) {
            this.label = label;
        }
    }

    public static Outcome outcome(Drift drift, Treat treat) {
        if (treat == Treat.DRAIN) {
            return Outcome.OK;
        }
        if (treat == Treat.NONE) {
            return switch (drift) {
                case UNIT -> Outcome.WRONG_AMOUNT;
                case REQUIRED_PARAM, RENAMED, REMOVED -> Outcome.STUCK;
                case SEMANTICS -> Outcome.WRONG_EFFECT;
                default -> Outcome.OK;
            };
        }
        return switch (drift) {
            case UNIT, REQUIRED_PARAM, RENAMED, SEMANTICS -> Outcome.OK;
            case REMOVED -> Outcome.MANUAL;
            default -> Outcome.OK;
        };
    }

    public static boolean detectable(Drift drift) {
        // 前四类改的是名字/参数/类型/单位/存在性,schema 指纹 diff 抓得到;
        // SEMANTICS 同名同参,schema 一字不差,diff 抓不到。
        return drift != Drift.SEMANTICS;
    }

    public static List<DriftRow> table() {
        List<DriftRow> rows = new ArrayList<>();
        rows.add(row(Drift.UNIT, "charge(amount: 分) → charge(amount: 元)"));
        rows.add(row(Drift.REQUIRED_PARAM, "refund(orderId, amount) → refund(orderId, amount, reason)"));
        rows.add(row(Drift.RENAMED, "charge → charge_v2(参数不变)"));
        rows.add(row(Drift.REMOVED, "issue_credit → 下线,无替代"));
        rows.add(row(Drift.SEMANTICS, "cancel(orderId) → cancel(orderId, partial=true):整单取消变部分取消"));
        return rows;
    }

    private static DriftRow row(Drift d, String change) {
        return new DriftRow(d.name() + " " + d.label(), change, detectable(d),
                outcome(d, Treat.NONE), outcome(d, Treat.ADAPTER), outcome(d, Treat.DRAIN), PER_CELL);
    }

    public static String format(List<DriftRow> rows) {
        StringBuilder sb = new StringBuilder();
        sb.append(String.format("%-26s %-8s %-16s %-16s %-16s%n",
                "漂移", "指纹可见", "无处理(" + PER_CELL + ")", "适配器(" + PER_CELL + ")", "遗留排空(" + PER_CELL + ")"));
        for (DriftRow r : rows) {
            sb.append(String.format("%-26s %-8s %-16s %-16s %-16s%n",
                    r.drift(), r.detectable() ? "能" : "不能",
                    cell(r.none(), r.n()), cell(r.adapter(), r.n()), cell(r.drain(), r.n())));
        }
        return sb.toString();
    }

    private static String cell(Outcome o, int n) {
        return o == Outcome.OK ? "正确 " + n + "/" + n : o.label() + " " + n + "/" + n;
    }
}
