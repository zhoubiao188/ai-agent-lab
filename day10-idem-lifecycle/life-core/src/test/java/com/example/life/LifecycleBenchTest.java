package com.example.life;

import com.example.life.bench.BenchRow;
import com.example.life.bench.KeyRow;
import com.example.life.bench.KeyStrategyBench;
import com.example.life.bench.LifecycleBench;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 评测入口。跑一次 18 组配置 + 4 种键策略,把表格打出来给文章用。
 *
 * <p>断言只锁**结论的方向**,不锁精确数值 —— 数值会随机器和 H2 版本浮动,
 * 方向不会。方向错了就是设计错了。
 */
class LifecycleBenchTest {

    @Test
    void 生命周期评测() {
        List<BenchRow> rows = LifecycleBench.runAll();

        System.out.println();
        System.out.printf("%-26s %-16s %5s %6s %6s %6s %6s %6s %6s %6s %6s %7s %7s %8s%n",
                "配置", "剧本", "单量", "尝试", "执行", "重复单", "重复钱", "双通知", "漂移",
                "中间态", "拦截", "热峰", "冷表", "p95/ms");
        System.out.println("-".repeat(150));
        for (BenchRow r : rows) {
            System.out.printf("%-26s %-16s %5d %6d %6d %6d %6d %6d %6d %6d %6d %7d %7d %8.2f%n",
                    r.config(), r.scenario(), r.orders(), r.attempts(), r.executions(),
                    r.duplicateOrders(), r.duplicateMoney(), r.doubleNotify(), r.drift(),
                    r.stuck(), r.blocked(), r.hotPeak(), r.archiveRows(), r.p95Ms());
        }

        // 方向一:不做幂等,必然重复
        assertTrue(pick(rows, "L0", "P3").duplicateOrders() > 0, "无幂等必须出重复");

        // 方向二:24h 硬删在跨天剧本里必然漏
        BenchRow oneDay = pick(rows, "L2", "P3");
        assertTrue(oneDay.duplicateOrders() > 0, "24h TTL 扛不住 7 天重试");

        // 方向三:24h 硬删能扛住秒级重试
        assertEquals(0, pick(rows, "L2", "P1").duplicateOrders());

        // 方向四:分级归档在三个剧本里都必须零重复
        for (String scn : List.of("P1", "P2", "P3")) {
            assertEquals(0, pick(rows, "L4", scn).duplicateOrders(), "归档后不该重复");
        }

        // 方向五:账本唯一 + 分级归档,零重复零双通知,但中间态一个都没修好
        for (String scn : List.of("P1", "P2", "P3")) {
            BenchRow r = pick(rows, "L5", scn);
            assertEquals(0, r.duplicateOrders());
            assertEquals(0, r.duplicateMoney());
            assertEquals(0, r.doubleNotify());
            assertTrue(r.stuck() > 0, "幂等键不负责把中间态修好,这必须靠补偿任务");
        }
    }

    @Test
    void 键策略评测() {
        List<KeyRow> rows = KeyStrategyBench.runAll();

        System.out.println();
        System.out.printf("%-18s %6s %6s %8s %8s %8s %8s %8s %7s %6s %6s%n",
                "键策略", "意图", "尝试", "多扣", "重规划", "重建单", "误杀", "答错", "正确拒", "422", "双通知");
        System.out.println("-".repeat(125));
        for (KeyRow r : rows) {
            System.out.printf("%-18s %6d %6d %8d %8d %8d %8d %8d %7d %6d %6d%n",
                    r.strategy(), r.intents(), r.attempts(), r.overCharged(),
                    r.dupFromReplan(), r.dupFromRecreate(), r.falseReject(), r.wrongAmount(),
                    r.correctedRejected(), r.blocked422(), r.doubleNotify());
        }

        KeyRow client = pickKey(rows, "客户端");
        assertEquals(0, client.dupFromReplan(), "客户端键在重规划后仍然有效");
        assertEquals(0, client.falseReject(), "也不该误杀复购");

        KeyRow content = pickKey(rows, "请求体");
        assertTrue(content.falseReject() > 0, "内容键必然误杀复购");
        assertTrue(content.wrongAmount() > 0, "内容键在金额被改时必然答错");

        KeyRow agent = pickKey(rows, "Agent");
        assertTrue(agent.dupFromReplan() > 0, "重规划换 stepId 就会多扣");
        assertTrue(agent.doubleNotify() > 0, "一个意图两次扣款,用户就会收到两条短信");
    }

    private static BenchRow pick(List<BenchRow> rows, String configPrefix, String scnPrefix) {
        return rows.stream()
                .filter(r -> r.config().startsWith(configPrefix) && r.scenario().startsWith(scnPrefix))
                .findFirst()
                .orElseThrow();
    }

    private static KeyRow pickKey(List<KeyRow> rows, String prefix) {
        return rows.stream().filter(r -> r.strategy().startsWith(prefix)).findFirst().orElseThrow();
    }
}
