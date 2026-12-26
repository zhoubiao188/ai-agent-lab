package com.example.reconcile;

import com.example.reconcile.bench.MigrationBench;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 把四张表打出来。文章里的每一个数字都来自这里的一次运行,
 * 复现命令:{@code mvn -o -pl reconcile-core test -Dtest=ReportTest}。
 */
class ReportTest {

    @Test
    @DisplayName("表1 五档配置 × 七类在途场景")
    void table1() {
        System.out.println();
        System.out.println("=== 表1 五档配置 × 七类在途场景(每格 60 次,共 2,100 次迁移)===");
        System.out.println(MigrationBench.formatMatrix(MigrationBench.matrix()));
    }

    @Test
    @DisplayName("表2 对账查询超时策略")
    void table2() {
        System.out.println();
        System.out.println("=== 表2 对账查询超时策略(C3 固定,6 场景 × 60 次 = 360 次/档)===");
        System.out.println(MigrationBench.formatQuery(MigrationBench.queryTimeout()));
    }

    @Test
    @DisplayName("表3 排水先行的等待上限")
    void table3() {
        System.out.println();
        System.out.println("=== 表3 排水先行(400 次迁移时刻)===");
        System.out.println(MigrationBench.formatDrain(MigrationBench.drainScan()));
    }

    @Test
    @DisplayName("表4 契约漂移类型 × 处理方式")
    void table4() {
        System.out.println();
        System.out.println("=== 表4 五类契约漂移 × 三种处理(每格 120 次)===");
        System.out.println(MigrationBench.formatDrift(MigrationBench.driftTable()));
    }
}
