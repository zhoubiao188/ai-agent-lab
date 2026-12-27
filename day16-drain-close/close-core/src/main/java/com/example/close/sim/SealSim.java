package com.example.close.sim;

import com.example.close.util.Rng;
import com.example.close.util.Stats;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 表 2:封口策略 —— 排空通道还接不接新单。
 *
 * <p>切流 t=0 之后,旧客户端(老 SDK、没刷新的页面、别人的定时任务)还在按衰减的速率打过来。
 * 排空通道如果继续接这些新调用,「排空」就变成了一场追逐战:每接一单,排空终点就被往后推一截。
 * 一旦封口(新调用一律 410),剩下的只是「封口之前受理过的那些」何时结清。
 */
public final class SealSim {

    public static final long SEED = 20261227L;
    public static final int VERSIONS = 1000;
    public static final double HORIZON = 30 * 86400.0;
    public static final double DAY = 86400.0;

    /** 残余流量:λ(t) = 6/天 × (1 + t/3天)^-1.2。长尾衰减,不是指数截断 —— 老客户端会一直零星地来。 */
    private static final double LAMBDA0 = 6.0 / DAY;
    private static final double TAU = 3.0 * DAY;
    private static final double SHAPE = 1.2;

    public record Row(String code, String label, String grace, int total, int notDrained, double notDrainedPct,
                      double meanDays, double p95Days, double meanNewCalls) {
    }

    /** 一笔调用的结清时长:80% ≤1h,14% ≤1d,5% ≤7d,0.8% ≤30d,0.2% ≤90d。 */
    static double settle(double u) {
        return CloseSim.pick(u,
                new double[]{0.80, 0.14, 0.05, 0.008, 0.002},
                new double[]{0, 3600, 86400, 604800, 2592000},
                new double[]{3600, 86400, 604800, 2592000, 7776000});
    }

    static double lambda(double t) {
        return LAMBDA0 * Math.pow(1 + t / TAU, -SHAPE);
    }

    public static List<Row> rows() {
        record Policy(String code, String label, String grace, double sealSec) {
        }
        List<Policy> policies = List.of(
                new Policy("P0", "不封口(排空通道兼收新单)", "∞", Double.POSITIVE_INFINITY),
                new Policy("P1", "宽限 24h 后封口", "24h", DAY),
                new Policy("P2", "宽限 1h 后封口", "1h", 3600),
                new Policy("P3", "立即封口(新调用一律 410)", "0", 0));

        List<Row> out = new ArrayList<>();
        for (Policy p : policies) {
            List<Double> days = new ArrayList<>();
            int notDrained = 0;
            int newCalls = 0;
            for (int v = 0; v < VERSIONS; v++) {
                Rng.Stream st = new Rng.Stream(Rng.mix(SEED ^ (v * 0x9E3779B9L + 17)));
                double drainEnd = settle(st.next());          // 封口时刻已有的那一笔在途
                int accepted = 0;
                double t = 0;
                while (true) {
                    t += st.exp(LAMBDA0);
                    if (t > HORIZON) {
                        break;
                    }
                    double s = settle(st.next());
                    boolean candidate = st.next() < lambda(t) / LAMBDA0;
                    if (candidate && t <= p.sealSec()) {
                        accepted++;
                        drainEnd = Math.max(drainEnd, t + s);
                    }
                }
                newCalls += accepted;
                if (drainEnd > HORIZON) {
                    notDrained++;
                    days.add(HORIZON / DAY);
                } else {
                    days.add(drainEnd / DAY);
                }
            }
            out.add(new Row(p.code(), p.label(), p.grace(), VERSIONS, notDrained,
                    Stats.pct(notDrained / (double) VERSIONS),
                    Stats.round(Stats.mean(days)), Stats.round(Stats.p95(days)),
                    Stats.round(newCalls / (double) VERSIONS)));
        }
        return out;
    }

    public static String format(List<Row> rows) {
        StringBuilder sb = new StringBuilder();
        sb.append("\n=== 表2 封口策略:排空通道还接不接新单(1,000 个版本,观察 30 天) ===\n");
        sb.append(String.format(Locale.ROOT, "%-4s %-28s %6s %10s %10s %10s %10s %10s%n",
                "档", "策略", "宽限", "30天未排空", "占比", "平均天数", "p95天数", "新收单/版"));
        for (Row r : rows) {
            sb.append(String.format(Locale.ROOT, "%-4s %-28s %6s %10d %9.1f%% %10.2f %10.2f %10.2f%n",
                    r.code(), r.label(), r.grace(), r.notDrained(), r.notDrainedPct(),
                    r.meanDays(), r.p95Days(), r.meanNewCalls()));
        }
        return sb.toString();
    }

    public static void main(String[] args) {
        System.out.print(format(rows()));
    }
}
