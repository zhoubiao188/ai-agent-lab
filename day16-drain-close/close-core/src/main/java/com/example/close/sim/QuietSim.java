package com.example.close.sim;

import com.example.close.domain.Rule;
import com.example.close.domain.Shape;
import com.example.close.domain.Verdict;
import com.example.close.util.Stats;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 表 3:静默窗口扫描 vs 逐笔销账。
 *
 * <p>固定 G2(队列、租约、等回调都归零)之后,「看起来空了」。从最后一次可见活动起,
 * 再静默 W 小时就关 —— 这条规则能不能接住那些不在任何计数器里的尾巴?
 * 对照组是逐笔销账(G4)与写前意图 + 逐笔销账 + 24h 静默窗(G5)。
 */
public final class QuietSim {

    public record Row(String code, String label, String window, double windowSec,
                      int premature, double prematurePct, double meanSec, double p95Sec) {
    }

    private static final double[] WINDOWS = {3600, 21600, 86400, 259200, 604800, 2592000};
    private static final String[] WINDOW_LABEL = {"1h", "6h", "24h", "3d", "7d", "30d"};

    /** 最后一次可见活动之后,是否还有不在这几本账里的尾巴事件;有的话,它在多久之后落地。 */
    static double hiddenLag(Shape s, CloseSim.Timing t) {
        return switch (s) {
            case K3_ZOMBIE -> t.landZombie();
            case K4_UNKNOWN -> t.landUnknown();
            case K5_CALLBACK -> t.cbLost() ? t.exec() : -1;
            case K6_UNRECORDED -> t.landX();
            default -> -1;
        };
    }

    /** G2 的计数器(队列、租约、等回调)最后一次发生变化、也就是「看起来空了」的时刻。 */
    static double lastVisible(Shape s, CloseSim.Timing t) {
        return switch (s) {
            case K1_QUEUED -> t.queuedFinish();
            case K2_RUNNING -> t.finish();
            case K5_CALLBACK -> t.cbLost() ? 0 : t.callbackAt();
            default -> 0;
        };
    }

    public static List<Row> rows() {
        List<Row> out = new ArrayList<>();
        int episodes = CloseSim.EPISODES;
        for (int w = 0; w < WINDOWS.length; w++) {
            double win = WINDOWS[w];
            int premature = 0;
            List<Double> close = new ArrayList<>();
            for (int i = 0; i < episodes; i++) {
                Shape s = CloseSim.shapeOf(i);
                CloseSim.Timing t = CloseSim.draw(i);
                double lag = hiddenLag(s, t);
                double tObs = lastVisible(s, t);
                if (lag >= 0 && lag > win) {
                    premature++;
                }
                close.add(tObs + win);
            }
            out.add(new Row("W" + w, "静默窗 " + WINDOW_LABEL[w] + " 后关闭", WINDOW_LABEL[w], win,
                    premature, Stats.pct(premature / (double) episodes),
                    Stats.round(Stats.mean(close)), Stats.round(Stats.p95(close))));
        }

        // 对照组一:逐笔销账(G4),不等
        int p4 = 0;
        List<Double> c4 = new ArrayList<>();
        for (int i = 0; i < episodes; i++) {
            CloseSim.Outcome o = CloseSim.eval(i, CloseSim.shapeOf(i), Rule.G4_LEDGER);
            if (o.verdict() == Verdict.PREMATURE) {
                p4++;
            }
            c4.add(o.closeSec());
        }
        out.add(new Row("G4", "逐笔销账(不等静默)", "—", 0,
                p4, Stats.pct(p4 / (double) episodes), Stats.round(Stats.mean(c4)), Stats.round(Stats.p95(c4))));

        // 对照组二:写前意图 + 逐笔销账 + 24h 静默窗(G5)
        List<Double> c5 = new ArrayList<>();
        for (int i = 0; i < episodes; i++) {
            CloseSim.Outcome o = CloseSim.eval(i, CloseSim.shapeOf(i), Rule.G5_INTENT);
            c5.add(o.closeSec());
        }
        out.add(new Row("G5", "写前意图 + 逐笔销账 + 24h 静默窗", "24h", CloseSim.QUIET,
                0, 0.0, Stats.round(Stats.mean(c5)), Stats.round(Stats.p95(c5))));
        return out;
    }

    public static String format(List<Row> rows) {
        StringBuilder sb = new StringBuilder();
        sb.append("\n=== 表3 静默窗口扫描 vs 逐笔销账(1,000 个版本) ===\n");
        sb.append(String.format(Locale.ROOT, "%-4s %-32s %8s %10s %10s %12s %12s%n",
                "编号", "规则", "窗口", "误关", "误关率", "平均关闭", "p95关闭"));
        for (Row r : rows) {
            sb.append(String.format(Locale.ROOT, "%-4s %-32s %8s %10d %9.1f%% %12s %12s%n",
                    r.code(), r.label(), r.window(), r.premature(), r.prematurePct(),
                    CloseSim.fmt(r.meanSec()), CloseSim.fmt(r.p95Sec())));
        }
        return sb.toString();
    }

    public static void main(String[] args) {
        System.out.print(format(rows()));
    }
}
