package com.example.reconcile.bench;

import com.example.reconcile.util.Rng;
import com.example.reconcile.util.Stats;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * 表 3:先排空还是带在途搬家。
 *
 * <p>400 次"用户下一回合到来、会话要跨版本"的时刻。每个时刻会话手上可能有 0~3 笔在途调用,
 * 每笔的剩余时长有长尾(1% 卡在人工审批上,6 小时不会自己好)。
 *
 * <p>排水先行:有在途就等到归零再搬,最多等 W;等超了就放弃等待、带着在途走交班单(C4,正确)。
 * W 越大,走交班单的比例越低,但用户这一回合的延迟越高。
 */
public final class DrainSim {

    public static final int EVENTS = 400;
    public static final long SEED = 20261226L;

    private DrainSim() {
    }

    private static int inFlight(int i) {
        double r = Rng.of(SEED, 1L, i);
        if (r < 0.45) {
            return 0;
        }
        if (r < 0.75) {
            return 1;
        }
        if (r < 0.90) {
            return 2;
        }
        return 3;
    }

    private static long remainingSec(int i, int j) {
        double d = Rng.of(SEED, 2L, i, j);
        if (d < 0.60) {
            return 2;
        }
        if (d < 0.85) {
            return 10;
        }
        if (d < 0.95) {
            return 45;
        }
        if (d < 0.99) {
            return 180;
        }
        return 21_600;
    }

    private static long drainSec(int i) {
        int k = inFlight(i);
        long max = 0;
        for (int j = 0; j < k; j++) {
            max = Math.max(max, remainingSec(i, j));
        }
        return max;
    }

    public static List<DrainRow> scan() {
        long[] windows = {0, 10, 60, 300, Long.MAX_VALUE};
        String[] labels = {"0s(不等,直接交班单)", "10s", "60s", "300s", "∞(没上限)"};
        List<DrainRow> rows = new ArrayList<>();
        for (int wi = 0; wi < windows.length; wi++) {
            long w = windows[wi];
            int fallback = 0;
            List<Double> lat = new ArrayList<>();
            for (int i = 0; i < EVENTS; i++) {
                long need = drainSec(i);
                if (need == 0) {
                    lat.add(0.0);
                } else if (need <= w) {
                    lat.add((double) need);
                } else {
                    fallback++;
                    lat.add((double) w);
                }
            }
            List<Long> sorted = new ArrayList<>();
            for (double d : lat) {
                sorted.add((long) d);
            }
            double p50 = Stats.median(lat);
            long p95 = Stats.p95(sorted);
            long max = sorted.stream().mapToLong(Long::longValue).max().orElse(0);
            rows.add(new DrainRow(labels[wi], EVENTS, fallback,
                    Stats.round(fallback * 100.0 / EVENTS), p50, p95, max));
        }
        return rows;
    }

    public static String format(List<DrainRow> rows) {
        StringBuilder sb = new StringBuilder();
        sb.append(String.format("%-22s %8s %10s %10s %10s %10s%n",
                "等待上限", "走交班单", "占比", "p50(s)", "p95(s)", "max(s)"));
        for (DrainRow r : rows) {
            sb.append(String.format("%-22s %8d %9.1f%% %10.1f %10d %10d%n",
                    r.window(), r.fallback(), r.fallbackPct(), r.p50Sec(), (long) r.p95Sec(), (long) r.maxSec()));
        }
        return sb.toString();
    }

    public static void main(String[] args) {
        System.out.println(format(scan()));
        System.out.println(Arrays.toString(new long[]{inFlight(0), inFlight(1), inFlight(2)}));
    }
}
