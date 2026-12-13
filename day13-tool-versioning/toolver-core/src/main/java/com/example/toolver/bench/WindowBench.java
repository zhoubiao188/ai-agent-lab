package com.example.toolver.bench;

import com.example.toolver.catalog.Layout;
import com.example.toolver.util.Stats;

import java.util.ArrayList;
import java.util.List;

/**
 * 变更窗口实验:同样的 60 个改动,攒几天发一次。
 *
 * <p>这张表要回答的是"发布频率该多高",以及一个更尖锐的问题:
 * <b>攒发布这件事,到底是在省钱,还是在省别的东西?</b>
 *
 * <p>所以每一档跑两遍:一遍钉版本,一遍不钉。如果"每周一版"只在
 * 不钉版本的那一列里省钱,那它省下来的其实不是发布频率的钱,是
 * "没钉版本"的罚款 —— 这个区别决定了你该先去改哪个开关。
 */
public final class WindowBench {

    private static final int[] WINDOWS = {1, 3, 7, 14, 30};

    private WindowBench() {
    }

    public record Row(int batchDays, boolean pin, int releases, double hitPct, double costPer1k,
                      double deployHitPct, double avgWaitDays, int deferred) {
    }

    public static List<Row> run() {
        List<Row> out = new ArrayList<>();
        for (int w : WINDOWS) {
            out.add(one(w, true));
            out.add(one(w, false));
        }
        return out;
    }

    private static Row one(int w, boolean pin) {
        Strategy st = new Strategy("W" + w + (pin ? "-pin" : "-free"),
                Layout.FROZEN_DEPRECATED_TAIL, pin, w, true, 100, 0,
                (pin ? "钉版本," : "不钉版本,") + "每 " + w + " 天发一版");
        RolloutRow r = RolloutBench.run(st);
        return new Row(w, pin, r.releases(), r.hitPct(), r.costPer1k(),
                r.deployHitPct(),
                Stats.round(w / 2.0),
                com.example.toolver.catalog.VersionScript.standard()
                        .deferred(Layout.FROZEN_DEPRECATED_TAIL, true));
    }

    public static String format(List<Row> rows) {
        StringBuilder sb = new StringBuilder();
        sb.append(String.format("%-8s %-8s %6s %8s %9s %10s %9s%n",
                "窗口", "钉版本", "发布", "命中%", "元/千轮", "发布期%", "平均等待"));
        for (Row r : rows) {
            sb.append(String.format("%-8s %-8s %6d %7.1f%% %9.2f %9.1f%% %7.1f 天%n",
                    r.batchDays() + " 天", r.pin() ? "是" : "否", r.releases(), r.hitPct(),
                    r.costPer1k(), r.deployHitPct(), r.avgWaitDays()));
        }
        return sb.toString();
    }
}
