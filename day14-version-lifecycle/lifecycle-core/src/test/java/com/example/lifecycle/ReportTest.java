package com.example.lifecycle;

import com.example.lifecycle.bench.LifecycleBench;
import com.example.lifecycle.bench.LifecycleRow;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * 把四张表打出来。文章里的每一个数字都来自这里的一次运行,
 * 复现命令:{@code mvn -o -pl lifecycle-core test -Dtest=ReportTest}。
 */
class ReportTest {

    @Test
    @DisplayName("表1 寿命阶梯")
    void table1() {
        List<LifecycleRow> ladder = LifecycleBench.ladder();
        System.out.println();
        System.out.println("=== 表1 寿命阶梯(60 天测量窗 / 每天 10,000 轮 / 6,000 会话槽位)===");
        System.out.println(LifecycleBench.formatLadder(ladder));
        System.out.println();
        System.out.println("=== 表4 持有成本假设 × 最该选的寿命 ===");
        System.out.println(LifecycleBench.formatSensitivity(LifecycleBench.sensitivity(ladder)));
    }

    @Test
    @DisplayName("表2 迁移方式")
    void table2() {
        System.out.println();
        System.out.println("=== 表2 迁移方式(最长寿命 3d / 空闲过期 7d)===");
        System.out.println(LifecycleBench.formatMigration(LifecycleBench.migration()));
    }

    @Test
    @DisplayName("表3 租约扫描")
    void table3() {
        System.out.println();
        System.out.println("=== 表3 租约扫描(空闲过期 7d + 最长寿命 3d + 检查点·惰性)===");
        System.out.println(LifecycleBench.formatLease(LifecycleBench.leaseScan()));
    }
}
