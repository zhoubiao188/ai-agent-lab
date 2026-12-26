package com.example.reconcile.bench;

import com.example.reconcile.domain.Outcome;
import com.example.reconcile.domain.Scenario;
import com.example.reconcile.domain.Strategy;
import com.example.reconcile.engine.QueryPolicy;
import com.example.reconcile.engine.ReconcileEngine;

import java.util.ArrayList;
import java.util.List;

/**
 * 四张表的数据与文本格式。文章里的每一个数字都来自这里的一次运行,
 * 复现命令:{@code mvn -o -pl reconcile-core test -Dtest=ReportTest}。
 */
public final class MigrationBench {

    public static final int PER_CELL = 60;
    public static final long BASE_SEED = 20261226L;
    public static final double[] Q_RATES = {0.05, 0.15, 0.30};
    public static final int QUERY_EVENTS_PER_SCENARIO = 60;

    private static final ReconcileEngine ENGINE = new ReconcileEngine();

    private MigrationBench() {
    }

    // ---------------------------------------------------------------- 表 1

    public static List<MatrixRow> matrix() {
        List<MatrixRow> rows = new ArrayList<>();
        Outcome[] all = Outcome.values();
        for (Strategy st : Strategy.values()) {
            List<Outcome> cells = new ArrayList<>();
            int[] cnt = new int[all.length];
            for (Scenario sc : Scenario.values()) {
                int[] cell = new int[all.length];
                for (int i = 0; i < PER_CELL; i++) {
                    Outcome o = ENGINE.run(sc, st).outcome();
                    cell[o.ordinal()]++;
                    cnt[o.ordinal()]++;
                }
                cells.add(majority(cell));
            }
            rows.add(new MatrixRow(st.code(), st.label(), List.copyOf(cells),
                    cnt[Outcome.OK.ordinal()], cnt[Outcome.DUPLICATE.ordinal()],
                    cnt[Outcome.WRONG_AMOUNT.ordinal()], cnt[Outcome.SILENT_LOSS.ordinal()],
                    cnt[Outcome.STUCK.ordinal()], cnt[Outcome.MANUAL.ordinal()],
                    PER_CELL * Scenario.values().length));
        }
        return rows;
    }

    public static Outcome cellOutcome(Strategy st, Scenario sc) {
        return ENGINE.run(sc, st).outcome();
    }

    private static Outcome majority(int[] cnt) {
        int best = 0;
        for (int i = 1; i < cnt.length; i++) {
            if (cnt[i] > cnt[best]) {
                best = i;
            }
        }
        return Outcome.values()[best];
    }

    public static String formatMatrix(List<MatrixRow> rows) {
        StringBuilder sb = new StringBuilder();
        sb.append(String.format("%-3s %-18s", "档", "配置"));
        for (Scenario sc : Scenario.values()) {
            sb.append(String.format(" %-6s", sc.name()));
        }
        sb.append(String.format(" | %8s %8s %6s %6s %6s %6s %6s%n",
                "正确率", "正确", "重复", "金额错", "丢单", "卡住", "人工"));
        for (MatrixRow r : rows) {
            sb.append(String.format("%-3s %-18s", r.code(), r.label()));
            for (Outcome o : r.cells()) {
                sb.append(String.format(" %-6s", o.label()));
            }
            sb.append(String.format(" | %7.1f%% %8d %5d %6d %6d %6d %6d%n",
                    r.okPct(), r.ok(), r.dup(), r.wrong(), r.loss(), r.stuck(), r.manual()));
        }
        return sb.toString();
    }

    // ---------------------------------------------------------------- 表 2

    public static List<QueryRow> queryTimeout() {
        Scenario[] scs = {Scenario.S1, Scenario.S2, Scenario.S3, Scenario.S4, Scenario.S5, Scenario.S6};
        List<QueryRow> rows = new ArrayList<>();
        for (QueryPolicy qp : QueryPolicy.values()) {
            int[][] bad = new int[Q_RATES.length][3];
            for (int qi = 0; qi < Q_RATES.length; qi++) {
                for (int si = 0; si < scs.length; si++) {
                    for (int i = 0; i < QUERY_EVENTS_PER_SCENARIO; i++) {
                        long seed = BASE_SEED + (si * 1000L + i) * 1_000_003L;
                        Outcome o = ENGINE.run(scs[si], Strategy.C3_ADAPTER, Q_RATES[qi], seed, qp).outcome();
                        switch (o) {
                            case OK -> {
                            }
                            case DUPLICATE -> bad[qi][0]++;
                            case SILENT_LOSS -> bad[qi][1]++;
                            default -> bad[qi][2]++;
                        }
                    }
                }
            }
            rows.add(new QueryRow(qp.code(), qp.label(), qp.shape(), Q_RATES.clone(), bad));
        }
        return rows;
    }

    public static String formatQuery(List<QueryRow> rows) {
        StringBuilder sb = new StringBuilder();
        sb.append(String.format("%-3s %-40s %-8s %12s %12s %12s%n",
                "策略", "超时处理", "出错形态", "q=5%", "q=15%", "q=30%"));
        for (QueryRow r : rows) {
            sb.append(String.format("%-3s %-40s %-8s", r.code(), r.label(), r.shape()));
            for (int qi = 0; qi < r.rates().length; qi++) {
                sb.append(String.format(" %12s", cell(r.bad()[qi])));
            }
            sb.append('\n');
        }
        return sb.toString();
    }

    private static String cell(int[] b) {
        List<String> parts = new ArrayList<>();
        if (b[0] > 0) {
            parts.add("重复" + b[0]);
        }
        if (b[1] > 0) {
            parts.add("丢单" + b[1]);
        }
        if (b[2] > 0) {
            parts.add("挂起" + b[2]);
        }
        return parts.isEmpty() ? "0" : String.join(" ", parts);
    }

    // ---------------------------------------------------------------- 表 3 / 表 4

    public static List<DrainRow> drainScan() {
        return DrainSim.scan();
    }

    public static String formatDrain(List<DrainRow> rows) {
        return DrainSim.format(rows);
    }

    public static List<DriftRow> driftTable() {
        return DriftBench.table();
    }

    public static String formatDrift(List<DriftRow> rows) {
        return DriftBench.format(rows);
    }

    // ---------------------------------------------------------------- 假设

    public static List<String> assumptions() {
        return List.of(
                "金额:每笔在途调用 1200 分(12.00 元)",
                "幂等键是通道级的:v1 与 v2 调同一个支付通道,键空间共用(pay-v1:op-xxx)",
                "v2 的 charge 参数语义变为 amount(元);v1 是 amount(分)",
                "老发券接口 issue_credit 不支持幂等键,只能按业务单号查",
                "表 1:每格 60 次,5 档 × 7 场景 = 2,100 次迁移事件",
                "表 2:固定 C3,6 个无并发场景 × 60 次 = 360 次 / 档 × 3 档超时率",
                "表 3:400 次迁移时刻;45% 干净 / 30% 1 笔 / 15% 2 笔 / 10% 3 笔在途,1% 在途卡 6h 人工审批",
                "表 4:五类漂移 × 三种处理,每格 120 次调用"
        );
    }
}
