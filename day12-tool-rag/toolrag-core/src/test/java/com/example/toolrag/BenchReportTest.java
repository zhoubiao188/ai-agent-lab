package com.example.toolrag;

import com.example.toolrag.bench.ChurnBench;
import com.example.toolrag.bench.KSweep;
import com.example.toolrag.bench.Row;
import com.example.toolrag.bench.ToolBench;
import com.example.toolrag.bench.VagueSweep;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * 打印全部评测表。跑这一条就能复现文章里的每一个数字:
 * mvn -pl toolrag-core test -Dtest=BenchReportTest
 */
class BenchReportTest {

    @Test
    void printEverything() {
        System.out.println("== 目录 ==");
        System.out.println(KSweep.catalogSummary());

        List<Row> rows = ToolBench.runAll();
        System.out.println();
        System.out.println("== 表1 装载策略 × 240 轮 ==");
        System.out.println(ToolBench.format(rows));

        System.out.println();
        System.out.println("== 表2 top-K 扫描 ==");
        System.out.println(KSweep.format(KSweep.run()));

        System.out.println();
        System.out.println("== 表3 工具集变更率 ==");
        System.out.println(ChurnBench.format(ChurnBench.run()));

        System.out.println();
        System.out.println("== 表4 模糊追问占比 ==");
        System.out.println(VagueSweep.format(VagueSweep.run()));

        System.out.println();
        System.out.println("== 明细 ==");
        for (Row r : rows) {
            System.out.printf("%s | 误伤率 %.1f%% 缺失率 %.1f%%%n",
                    r.config(), r.harmful() * 100.0 / r.turns(), r.absent() * 100.0 / r.turns());
        }
    }
}
