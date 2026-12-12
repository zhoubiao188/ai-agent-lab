package com.example.toolrag.util;

import java.util.ArrayList;
import java.util.List;

/** 统计小工具:平均数、p95、保留三位。 */
public final class Stats {

    private Stats() {
    }

    public static double avg(List<Double> xs) {
        return xs.isEmpty() ? 0 : xs.stream().mapToDouble(Double::doubleValue).average().orElse(0);
    }

    public static long avgLong(List<Long> xs) {
        return xs.isEmpty() ? 0 : Math.round(xs.stream().mapToLong(Long::longValue).average().orElse(0));
    }

    public static long p95(List<Long> xs) {
        if (xs.isEmpty()) {
            return 0;
        }
        List<Long> sorted = new ArrayList<>(xs);
        sorted.sort(Long::compareTo);
        int idx = (int) Math.ceil(sorted.size() * 0.95) - 1;
        return sorted.get(Math.max(0, Math.min(idx, sorted.size() - 1)));
    }

    public static double pct(double v) {
        return round(v * 100);
    }

    public static double round(double v) {
        return Math.round(v * 1000) / 1000.0;
    }
}
