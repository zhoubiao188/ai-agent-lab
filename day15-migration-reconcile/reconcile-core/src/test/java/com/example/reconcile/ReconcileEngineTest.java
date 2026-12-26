package com.example.reconcile;

import com.example.reconcile.domain.Outcome;
import com.example.reconcile.domain.Scenario;
import com.example.reconcile.domain.Strategy;
import com.example.reconcile.engine.QueryPolicy;
import com.example.reconcile.engine.ReconcileEngine;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReconcileEngineTest {

    private final ReconcileEngine engine = new ReconcileEngine();

    @Test
    @DisplayName("C0 摘要直搬:已发生的全重复,只蒙对未生效的,单位漂移多扣 100 倍")
    void c0() {
        assertEquals(Outcome.DUPLICATE, run(Scenario.S1, Strategy.C0_SUMMARY));
        assertEquals(Outcome.DUPLICATE, run(Scenario.S2, Strategy.C0_SUMMARY));
        assertEquals(Outcome.OK, run(Scenario.S3, Strategy.C0_SUMMARY));
        assertEquals(Outcome.DUPLICATE, run(Scenario.S4, Strategy.C0_SUMMARY));
        assertEquals(Outcome.WRONG_AMOUNT, run(Scenario.S5, Strategy.C0_SUMMARY));
        assertEquals(Outcome.STUCK, run(Scenario.S6, Strategy.C0_SUMMARY));
        assertEquals(Outcome.STUCK, run(Scenario.S7, Strategy.C0_SUMMARY));
        // 1200 分被 v2 当成 1200 元
        assertEquals(120_000, engine.run(Scenario.S5, Strategy.C0_SUMMARY).totalCents());
    }

    @Test
    @DisplayName("C1 带原始键盲重放:键是通道级的,已生效的都能被去重,但记录丢了照样重复")
    void c1() {
        assertEquals(Outcome.OK, run(Scenario.S1, Strategy.C1_MANIFEST));
        assertEquals(Outcome.OK, run(Scenario.S2, Strategy.C1_MANIFEST));
        assertEquals(Outcome.OK, run(Scenario.S3, Strategy.C1_MANIFEST));
        assertEquals(Outcome.DUPLICATE, run(Scenario.S4, Strategy.C1_MANIFEST));
        assertEquals(Outcome.WRONG_AMOUNT, run(Scenario.S5, Strategy.C1_MANIFEST));
        assertEquals(Outcome.STUCK, run(Scenario.S6, Strategy.C1_MANIFEST));
        assertEquals(Outcome.STUCK, run(Scenario.S7, Strategy.C1_MANIFEST));
    }

    @Test
    @DisplayName("C2 先查后放 + 资源水线:台账丢了也能按业务单号把 S4 捞回来")
    void c2() {
        assertEquals(Outcome.OK, run(Scenario.S1, Strategy.C2_LOOKUP));
        assertEquals(Outcome.OK, run(Scenario.S2, Strategy.C2_LOOKUP));
        assertEquals(Outcome.OK, run(Scenario.S3, Strategy.C2_LOOKUP));
        assertEquals(Outcome.OK, run(Scenario.S4, Strategy.C2_LOOKUP));
        assertEquals(Outcome.WRONG_AMOUNT, run(Scenario.S5, Strategy.C2_LOOKUP));
        assertEquals(Outcome.STUCK, run(Scenario.S6, Strategy.C2_LOOKUP));
        assertEquals(Outcome.STUCK, run(Scenario.S7, Strategy.C2_LOOKUP));
    }

    @Test
    @DisplayName("C3 加适配器与排空:S5 换算成 12.00 元,S6 走旧契约一次扣对;但 S7 双投还是双发")
    void c3() {
        assertEquals(Outcome.OK, run(Scenario.S1, Strategy.C3_ADAPTER));
        assertEquals(Outcome.OK, run(Scenario.S5, Strategy.C3_ADAPTER));
        assertEquals(1200, engine.run(Scenario.S5, Strategy.C3_ADAPTER).totalCents());
        assertEquals(Outcome.OK, run(Scenario.S6, Strategy.C3_ADAPTER));
        assertEquals(Outcome.DUPLICATE, run(Scenario.S7, Strategy.C3_ADAPTER));
        assertEquals(2, engine.run(Scenario.S7, Strategy.C3_ADAPTER).charges());
    }

    @Test
    @DisplayName("C4 单一归属栅栏:同一个移交给出的恢复权只认一个恢复者,七类场景全对")
    void c4() {
        for (Scenario sc : Scenario.values()) {
            assertEquals(Outcome.OK, run(sc, Strategy.C4_FENCED), sc + " 应正确");
        }
        ReconcileEngine.EventResult r = engine.run(Scenario.S7, Strategy.C4_FENCED);
        assertEquals(1, r.charges());
        assertTrue(r.trace().stream().anyMatch(t -> t.contains("fenced")), "轨迹里应出现栅栏拒绝");
    }

    @Test
    @DisplayName("轨迹能讲清楚每一步:查账命中时说 APPLIED,盲重放时明确不查账")
    void trace() {
        ReconcileEngine.EventResult c2 = engine.run(Scenario.S1, Strategy.C2_LOOKUP);
        assertTrue(c2.trace().stream().anyMatch(t -> t.contains("APPLIED")));
        ReconcileEngine.EventResult c1 = engine.run(Scenario.S1, Strategy.C1_MANIFEST);
        assertTrue(c1.trace().stream().anyMatch(t -> t.contains("盲重放")));
    }

    @Test
    @DisplayName("超时当未执行(P0):只有无键的资源水线会重复扣款")
    void timeoutAsNotApplied() {
        assertEquals(Outcome.DUPLICATE, engine.run(Scenario.S4, Strategy.C3_ADAPTER, 1.0, 7L, QueryPolicy.P0_TIMEOUT_AS_NOT_APPLIED).outcome());
        // 有原键的,照常重放也被通道去重
        assertEquals(Outcome.OK, engine.run(Scenario.S1, Strategy.C3_ADAPTER, 1.0, 7L, QueryPolicy.P0_TIMEOUT_AS_NOT_APPLIED).outcome());
    }

    @Test
    @DisplayName("超时当已执行(P1):未生效的调用被静默跳过,扣款为 0 却报完成")
    void timeoutAsApplied() {
        ReconcileEngine.EventResult r = engine.run(Scenario.S3, Strategy.C3_ADAPTER, 1.0, 7L, QueryPolicy.P1_TIMEOUT_AS_APPLIED);
        assertEquals(Outcome.SILENT_LOSS, r.outcome());
        assertEquals(0, r.charges());
        // 已经生效的,跳过恰好没事
        assertEquals(Outcome.OK, engine.run(Scenario.S1, Strategy.C3_ADAPTER, 1.0, 7L, QueryPolicy.P1_TIMEOUT_AS_APPLIED).outcome());
    }

    @Test
    @DisplayName("超时挂起(P2):不重复不丢单,但无论真相如何都卡住")
    void hold() {
        assertEquals(Outcome.STUCK, engine.run(Scenario.S1, Strategy.C3_ADAPTER, 1.0, 7L, QueryPolicy.P2_HOLD).outcome());
        assertEquals(Outcome.STUCK, engine.run(Scenario.S3, Strategy.C3_ADAPTER, 1.0, 7L, QueryPolicy.P2_HOLD).outcome());
    }

    @Test
    @DisplayName("重查两次后仍超时→同键兜底(P4):有键的照常执行/去重,无键的挂起")
    void retryThenSameKey() {
        double q = 1.0;
        assertEquals(Outcome.OK, engine.run(Scenario.S1, Strategy.C3_ADAPTER, q, 7L, QueryPolicy.P4_RETRY_SAME_KEY).outcome());
        assertEquals(Outcome.OK, engine.run(Scenario.S3, Strategy.C3_ADAPTER, q, 7L, QueryPolicy.P4_RETRY_SAME_KEY).outcome());
        assertEquals(Outcome.STUCK, engine.run(Scenario.S4, Strategy.C3_ADAPTER, q, 7L, QueryPolicy.P4_RETRY_SAME_KEY).outcome());
    }

    @Test
    @DisplayName("重查能救命:q=0.5 时 P3 的挂起数远小于 P2(只统计单事件轨迹)")
    void retryReducesHold() {
        int stuckP2 = 0;
        int stuckP3 = 0;
        for (int i = 0; i < 400; i++) {
            long seed = 20261226L + i * 1_000_003L;
            if (engine.run(Scenario.S3, Strategy.C3_ADAPTER, 0.5, seed, QueryPolicy.P2_HOLD).outcome() == Outcome.STUCK) {
                stuckP2++;
            }
            if (engine.run(Scenario.S3, Strategy.C3_ADAPTER, 0.5, seed, QueryPolicy.P3_RETRY_HOLD).outcome() == Outcome.STUCK) {
                stuckP3++;
            }
        }
        assertTrue(stuckP2 > 150, "P2 至少挂起一半以上,实测 " + stuckP2);
        assertTrue(stuckP3 < stuckP2 / 2, "P3 重查两次应显著降低挂起:P2=" + stuckP2 + " P3=" + stuckP3);
    }

    private Outcome run(Scenario sc, Strategy st) {
        return engine.run(sc, st).outcome();
    }
}
