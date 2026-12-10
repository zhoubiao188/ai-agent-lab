package com.example.life.bench;

import com.example.life.retention.RetentionPolicy;

/**
 * 一次评测的配置。三个变量必须互相独立,否则数字没法解释:
 *
 * <p>1、{@code policy}:键活多久、过期怎么处理。
 * <p>2、{@code ledgerConstraint}:业务事实层有没有硬约束。它跟 TTL 半点关系没有,
 * 却是"键过期后会不会重复扣款"的第二个自变量。
 * <p>3、{@code note}:这个配置想证明什么。
 */
public record BenchConfig(String name, RetentionPolicy policy, boolean ledgerConstraint, String note) {

    public static BenchConfig none() {
        return new BenchConfig("L0 · 无幂等", RetentionPolicy.none(), false, "基线,证明重复确实会发生");
    }

    public static BenchConfig fixedOneHour() {
        return new BenchConfig("L1 · 1h 硬删", RetentionPolicy.fixedOneHour(), false,
                "短 TTL + 无兜底");
    }

    public static BenchConfig fixedOneDay() {
        return new BenchConfig("L2 · 24h 硬删", RetentionPolicy.fixedOneDay(), false,
                "最常见的生产配置");
    }

    public static BenchConfig fixedOneDayWithLedger() {
        return new BenchConfig("L3 · 24h 硬删 + 账本唯一", RetentionPolicy.fixedOneDayWithLedger(),
                true, "键会死,但钱只会出去一次");
    }

    public static BenchConfig tiered() {
        return new BenchConfig("L4 · 24h 热 + 90d 冷", RetentionPolicy.tiered(), false,
                "键会死,但事实记得住");
    }

    public static BenchConfig tieredWithLedger() {
        return new BenchConfig("L5 · 分级 + 账本唯一", RetentionPolicy.tieredWithLedger(), true,
                "推荐配置");
    }
}
