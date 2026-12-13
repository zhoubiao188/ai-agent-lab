package com.example.toolver;

import com.example.toolver.bench.GrayBench;
import com.example.toolver.bench.RetentionBench;
import com.example.toolver.bench.RolloutBench;
import com.example.toolver.bench.RolloutRow;
import com.example.toolver.bench.WindowBench;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 把四张表打出来。文章里的每一个数字都来自这里的一次运行,
 * 复现命令:{@code mvn -o -pl toolver-core test -Dtest=ReportTest}。
 */
class ReportTest {

    @Test
    @DisplayName("表1 发布策略阶梯")
    void table1() {
        List<RolloutRow> rows = RolloutBench.runAll();
        System.out.println();
        System.out.println("=== 表1 七种发布策略(60 天 / 每天 10,000 轮 / 6,000 活会话)===");
        System.out.println(RolloutBench.format(rows));
        for (RolloutRow r : rows) {
            System.out.printf("  %-20s 工具块 %4d tok/轮 · p95 %4d ms · pin错率 %.2f‰%n",
                    r.name(), r.toolTokensPerTurn(), r.p95Ms(), r.pinErrPer1k());
        }
        assertEquals(7, rows.size());
        assertTrue(rows.get(0).costPer1k() > rows.get(6).costPer1k());
    }

    @Test
    @DisplayName("表2 变更类型 × 排布的保留率")
    void table2() {
        System.out.println();
        System.out.println("=== 表2 一次变更之后,你的工具块还剩多少(60 次变更的平均)===");
        System.out.println(RetentionBench.format(RetentionBench.run()));
    }

    @Test
    @DisplayName("表3 变更窗口")
    void table3() {
        System.out.println();
        System.out.println("=== 表3 变更窗口:攒几天发一次 ===");
        System.out.println(WindowBench.format(WindowBench.run()));
    }

    @Test
    @DisplayName("表4 灰度与钉版本")
    void table4() {
        System.out.println();
        System.out.println("=== 表4 灰度比例 × 是否钉版本 ===");
        System.out.println(GrayBench.format(GrayBench.run()));
    }
}
