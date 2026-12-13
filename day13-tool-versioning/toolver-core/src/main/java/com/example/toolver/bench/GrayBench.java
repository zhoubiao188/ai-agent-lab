package com.example.toolver.bench;

import com.example.toolver.catalog.Layout;
import com.example.toolver.util.Stats;

import java.util.ArrayList;
import java.util.List;

/**
 * 灰度实验:发布后只让一部分新会话进新版本,三天后全量。
 *
 * <p>这是全篇最反直觉的一张表。<b>灰度本身不贵,贵的是"没有版本钥匙还想灰度"。</b>
 *
 * <p>钉了版本的会话,灰度期间只是在做"两批人各用各的版本",缓存互不干扰,
 * 成本几乎不动。没钉版本的会话,灰度等于让同一个会话在几轮之间来回横跳:
 * 第 3 轮在老版本,第 4 轮被摇到新版本 —— 它前面积累的 3 轮历史全部作废,
 * 再下一轮摇回去又作废一次。灰度比例越低,横跳次数越多。
 */
public final class GrayBench {

    private static final int[] SHARES = {0, 5, 25, 100};

    private GrayBench() {
    }

    public record Row(int grayPct, boolean pin, double hitPct, double costPer1k,
                      int pinErr, int maxVersions) {
    }

    public static List<Row> run() {
        List<Row> out = new ArrayList<>();
        for (int share : SHARES) {
            for (boolean pin : new boolean[]{true, false}) {
                Strategy st = new Strategy("G" + share + (pin ? "-pin" : "-free"),
                        Layout.FROZEN_DEPRECATED_TAIL, pin, 7, true, share, share == 0 ? 0 : 3,
                        "灰度 " + share + "%");
                RolloutRow r = RolloutBench.run(st);
                out.add(new Row(share, pin, r.hitPct(), r.costPer1k(), r.pinErr(), r.maxVersions()));
            }
        }
        return out;
    }

    public static String format(List<Row> rows) {
        StringBuilder sb = new StringBuilder();
        sb.append(String.format("%-8s %6s %8s %9s %7s %6s%n", "灰度比例", "钉版本", "命中%", "元/千轮", "pin错", "版本"));
        for (Row r : rows) {
            sb.append(String.format("%-8s %6s %7.1f%% %9.2f %7d %6d%n",
                    r.grayPct() + "%", r.pin() ? "是" : "否", r.hitPct(), r.costPer1k(),
                    r.pinErr(), r.maxVersions()));
        }
        return sb.toString();
    }
}
