package com.example.idem;

import com.example.idem.bench.BenchRow;
import com.example.idem.bench.IdemBench;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Locale;

/**
 * 跑测评并把表打出来。断言写得克制,因为这是评测不是精确性验证 ——
 * 换台机器、换个 JVM,H2 的线程调度会变,数字会有抖动,
 * 但五档之间的**数量级差别**是稳定的,那才是要证明的东西。
 */
class IdemBenchTest {

    @Test
    void runAndPrint() {
        List<BenchRow> rows = IdemBench.runAll();
        System.out.println();
        System.out.printf(Locale.ROOT, "%-14s %-14s %9s %9s %7s %8s %6s %6s%n",
                "配置", "剧本", "账本/单", "通知/单", "错乱", "成功", "拒绝", "错误");
        for (BenchRow r : rows) {
            System.out.printf(Locale.ROOT, "%-14s %-14s %9.2f %9.2f %7d %8d %6d %6d%n",
                    r.mode(), r.scenario(), r.ledgerPerOrder(), r.notifyPerOrder(),
                    r.corrupted(), r.accepted(), r.rejected(), r.errors());
        }
        System.out.println();

        for (BenchRow r : rows) {
            if (r.mode().startsWith("A4")) {
                Assertions.assertEquals(0, r.corrupted(), "A4 不许有状态错乱:" + r.scenario());
                Assertions.assertEquals(0, r.errors(), "A4 不应有 5xx:" + r.scenario());
                Assertions.assertTrue(r.notifyPerOrder() <= 1.0,
                        "A4 通知应一单一条:" + r.scenario());
            }
        }

        // S1/S2 里账本永远只动一次 —— 五档都开着一单一条的唯一索引
        for (BenchRow r : rows) {
            if (!r.scenario().startsWith("S3")) {
                Assertions.assertEquals(1.0, r.ledgerPerOrder(), 0.001,
                        "账本应为 1:" + r.mode() + "/" + r.scenario());
            }
        }

        // A3 在 S2 上应该跟 A0 一样烂 —— 这就是"唯一索引挡不住不同键"的证据
        BenchRow a3s2 = pick(rows, "A3", "S2");
        Assertions.assertTrue(a3s2.notifyPerOrder() > 6.0,
                "A3 在异键剧本里应大量重复发通知,实际 " + a3s2.notifyPerOrder());

        // A0 在 S3 上应该把已取消订单改成已支付 —— 这就是"没状态机"的代价
        BenchRow a0s3 = pick(rows, "A0", "S3");
        Assertions.assertEquals(a0s3.orders(), a0s3.corrupted(),
                "A0 应把所有已取消订单改成已支付");
    }

    private BenchRow pick(List<BenchRow> rows, String modePrefix, String scenarioPrefix) {
        return rows.stream()
                .filter(r -> r.mode().startsWith(modePrefix) && r.scenario().startsWith(scenarioPrefix))
                .findFirst().orElseThrow();
    }
}
