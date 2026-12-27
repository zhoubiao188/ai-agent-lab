package com.example.close.sim;

import com.example.close.util.Rng;
import com.example.close.util.Stats;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 表 4:墓碑保留期 × 三类迟到残余。
 *
 * <p>排空通道关掉之后,版本只剩一块墓碑(一个回答「这个版本已经下线,这条消息该怎么办」的路由表)。
 * 可残余不会因为通道关了就不来:通道的回调会迟到,没升级的旧客户端会重试,审计与监管回查会翻旧账。
 * 墓碑留多久,取决于最长的那条尾巴 —— 删早了,这些残余就只剩一个 404。
 */
public final class TombstoneSim {

    public static final long SEED = 20261227L;
    public static final int VERSIONS = 1000;
    private static final double DAY = 86400.0;

    enum Kind {CALLBACK, RETRY, AUDIT}

    record Residue(Kind kind, double lagSec) {
    }

    public record Row(String code, String label, int retentionDays, int total, int caught, int lost,
                      double caughtPct, int affectedVersions, double affectedPct,
                      int cbCaught, int cbTotal, int retryCaught, int retryTotal, int auditCaught, int auditTotal) {
    }

    private static double poisson(Rng.Stream st, double lambda) {
        double L = Math.exp(-lambda);
        double p = 1;
        int k = 0;
        do {
            k++;
            p *= st.next();
        } while (p > L);
        return Math.min(6, k - 1);
    }

    private static double lag(Rng.Stream st, double[] w, double[] lo, double[] hi) {
        return CloseSim.pick(st.next(), w, lo, hi);
    }

    private static List<Residue> residues(int v) {
        Rng.Stream st = new Rng.Stream(Rng.mix(SEED ^ (v * 0x100000001B3L + 91)));
        List<Residue> list = new ArrayList<>();
        double d = DAY;
        // R1 迟到回调:均值 1.2 笔/版本
        int n1 = (int) poisson(st, 1.2);
        for (int k = 0; k < n1; k++) {
            list.add(new Residue(Kind.CALLBACK, lag(st,
                    new double[]{0.85, 0.12, 0.025, 0.005},
                    new double[]{0, 7 * d, 30 * d, 90 * d},
                    new double[]{7 * d, 30 * d, 90 * d, 365 * d})));
        }
        // R2 旧客户端重试:均值 0.8 笔/版本
        int n2 = (int) poisson(st, 0.8);
        for (int k = 0; k < n2; k++) {
            list.add(new Residue(Kind.RETRY, lag(st,
                    new double[]{0.60, 0.25, 0.12, 0.03},
                    new double[]{0, 7 * d, 30 * d, 90 * d},
                    new double[]{7 * d, 30 * d, 90 * d, 365 * d})));
        }
        // R3 审计 / 监管回查:均值 0.5 笔/版本
        int n3 = (int) poisson(st, 0.5);
        for (int k = 0; k < n3; k++) {
            list.add(new Residue(Kind.AUDIT, lag(st,
                    new double[]{0.30, 0.40, 0.30},
                    new double[]{0, 90 * d, 365 * d},
                    new double[]{90 * d, 365 * d, 1095 * d})));
        }
        return list;
    }

    public static List<Row> rows() {
        int[][] retentions = {
                {0, 0}, {7, 7}, {30, 30}, {90, 90}, {365, 365}, {730, 730}, {-1, Integer.MAX_VALUE}
        };
        String[] labels = {"R0", "R1", "R2", "R3", "R4", "R5", "R6"};
        String[] names = {"0 天(关完就删)", "7 天", "30 天", "90 天", "365 天", "730 天", "永久保留"};

        List<List<Residue>> all = new ArrayList<>();
        for (int v = 0; v < VERSIONS; v++) {
            all.add(residues(v));
        }

        List<Row> out = new ArrayList<>();
        for (int k = 0; k < retentions.length; k++) {
            double keepSec = retentions[k][1] * DAY;
            int total = 0;
            int caught = 0;
            int affected = 0;
            int cbC = 0, cbT = 0, reC = 0, reT = 0, auC = 0, auT = 0;
            for (int v = 0; v < VERSIONS; v++) {
                boolean any = false;
                for (Residue r : all.get(v)) {
                    total++;
                    boolean ok = r.lagSec() <= keepSec;
                    switch (r.kind()) {
                        case CALLBACK -> { cbT++; if (ok) cbC++; }
                        case RETRY -> { reT++; if (ok) reC++; }
                        case AUDIT -> { auT++; if (ok) auC++; }
                    }
                    if (ok) {
                        caught++;
                    } else {
                        any = true;
                    }
                }
                if (any) {
                    affected++;
                }
            }
            out.add(new Row(labels[k], names[k], retentions[k][1], total, caught, total - caught,
                    Stats.pct(caught / (double) total), affected, Stats.pct(affected / (double) VERSIONS),
                    cbC, cbT, reC, reT, auC, auT));
        }
        return out;
    }

    public static String format(List<Row> rows) {
        StringBuilder sb = new StringBuilder();
        sb.append("\n=== 表4 墓碑保留期 × 三类迟到残余(1,000 个已关闭版本) ===\n");
        sb.append(String.format(Locale.ROOT, "%-4s %-16s %8s %8s %8s %8s %10s %14s %14s %14s%n",
                "编号", "保留期", "残余总数", "接住", "404", "接住率", "受影响版本", "迟到回调", "旧客户端重试", "审计回查"));
        for (Row r : rows) {
            sb.append(String.format(Locale.ROOT, "%-4s %-16s %8d %8d %8d %7.1f%% %10d %14s %14s %14s%n",
                    r.code(), r.label(), r.total(), r.caught(), r.lost(), r.caughtPct(),
                    r.affectedVersions(),
                    r.cbCaught() + "/" + r.cbTotal(), r.retryCaught() + "/" + r.retryTotal(),
                    r.auditCaught() + "/" + r.auditTotal()));
        }
        return sb.toString();
    }

    public static void main(String[] args) {
        System.out.print(format(rows()));
    }
}
