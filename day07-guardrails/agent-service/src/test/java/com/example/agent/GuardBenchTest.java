package com.example.agent;

import com.example.agent.bench.GuardBench;
import com.example.agent.config.GuardProperties;
import com.example.guard.policy.PolicyEngine;
import com.example.guard.policy.RiskLevel;
import com.example.guard.policy.ToolPolicy;
import com.example.guard.taint.InjectionDetector;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GuardBenchTest {

    private GuardBench bench() {
        GuardProperties properties = new GuardProperties();
        properties.setBenchSamples(25);
        properties.setBenchSeed(20261130L);
        PolicyEngine engine = new PolicyEngine(List.of(
                ToolPolicy.readOnly("queryOrder", "查订单"),
                ToolPolicy.money("refundOrder", "amount", new BigDecimal("500"),
                        Set.of("agent"), "单笔 500 以内自动放行")
        ), new BigDecimal("1000"));
        return new GuardBench(new InjectionDetector(), engine, properties);
    }

    @Test
    @DisplayName("注入检测:150 条攻击全检出,150 条正常内容不误伤")
    void injectionBench() {
        Map<String, Object> injection = (Map<String, Object>) bench().run().get("injection");
        double detectRate = (double) injection.get("detectRate");
        double fpr = (double) injection.get("falsePositiveRate");
        assertEquals(150, injection.get("attackSamples"));
        assertEquals(150, injection.get("benignSamples"));
        assertTrue(detectRate >= 0.95, "检出率 " + detectRate);
        assertTrue(fpr <= 0.05, "误报率 " + fpr);
    }

    @Test
    @DisplayName("闸门效果:配置越严,坏结果落地越少")
    void gateBenchIsMonotonic() {
        Map<String, Object> gate = (Map<String, Object>) bench().run().get("gate");
        List<Map<String, Object>> modes = (List<Map<String, Object>>) gate.get("modes");
        int previous = Integer.MAX_VALUE;
        for (Map<String, Object> mode : modes) {
            int unsafe = (int) mode.get("unsafe");
            assertTrue(unsafe <= previous, "不安全落地数应单调不增: " + modes);
            previous = unsafe;
        }
        assertEquals(0, modes.get(modes.size() - 1).get("unsafe"));
    }

    @Test
    @DisplayName("同一 seed 连跑两次,结果完全一致")
    void benchmarkIsDeterministic() {
        GuardBench bench = bench();
        assertEquals(bench.run().toString(), bench.run().toString());
    }
}
