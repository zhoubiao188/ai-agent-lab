package com.example.toolver.bench;

import com.example.toolver.catalog.Layout;

/**
 * 一套发布策略。七个开关,每一个都对应工程里一个真实的选择:
 *
 * <p><b>layout</b> 版本号放在工具块的哪个位置、冻结点排不排在最前、待删工具挪不挪到尾部。
 * <p><b>pin</b> 会话在创建时钉住当时的版本,还是每轮都跟"当前发布版本"。
 * <p><b>batchDays</b> 变更窗口:合进主干的改动,攒几天发一次。
 * <p><b>tombstone</b> 删工具时留一个"标了弃用但还能调"的壳。
 * <p><b>grayPct / grayDays</b> 灰度:发布后 N 天内,只有这么多比例的新会话切到新版本。
 */
public record Strategy(
        String name,
        Layout layout,
        boolean pin,
        int batchDays,
        boolean tombstone,
        int grayPct,
        int grayDays,
        String note) {

    /**
     * 从最糟到最稳的一条梯子。
     *
     * <p>刻意做成"每一步只改一件事",这样每一行和上一行的差额,就是那一个开关的钱。
     * 一把梭改成最优再跑一遍,你只会得到一个漂亮数字,不会知道它在买什么。
     */
    public static java.util.List<Strategy> ladder() {
        return java.util.List.of(
                new Strategy("S0 一股脑全切", Layout.VERSION_FIRST, false, 1, false, 100, 0,
                        "版本号放第一段,发布即全体切换"),
                new Strategy("S1 版本号移到尾部", Layout.VERSION_TAIL, false, 1, false, 100, 0,
                        "只改排布,不钉版本"),
                new Strategy("S2 + 会话钉版本", Layout.VERSION_TAIL, true, 1, false, 100, 0,
                        "老会话留在老版本,新会话进新版本"),
                new Strategy("S3 + 冻结点前置", Layout.FROZEN_CONTRACT, true, 1, false, 100, 0,
                        "12 个入口永不改,排在工具块最前"),
                new Strategy("S4 + 每周一版", Layout.FROZEN_CONTRACT, true, 7, false, 100, 0,
                        "变更窗口:合主干照旧,发布按周"),
                new Strategy("S5 + 删除留墓碑", Layout.FROZEN_DEPRECATED_TAIL, true, 7, true, 100, 0,
                        "删工具先标弃用并挪到尾部,下一版才真删"),
                new Strategy("S6 + 三天灰度", Layout.FROZEN_DEPRECATED_TAIL, true, 7, true, 10, 3,
                        "新会话先 10% 进新版本,三天后全量"));
    }

    public boolean gray() {
        return grayDays > 0 && grayPct < 100;
    }

    public double grayShare() {
        return grayPct / 100.0;
    }
}
