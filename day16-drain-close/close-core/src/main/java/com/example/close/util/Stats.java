package com.example.close.util;

import java.util.ArrayList;
import java.util.List;

/** 统计小工具:均值、中位数、p95、保留三位。 */
public final class Stats {

    private Stats() {
    }

    public static double round(double v) {
        return Math.round(v * 1000) / 1000.0;
    }

    public static double pct(double v) {
        return round(v * 100);
    }

    public static double mean(List<Double> xs) {
        if (xs.isEmpty()) {
            return 0;
        }
        double sum = 0;
        for (double x : xs) {
            sum += x;
        }
        return sum / xs.size();
    }

    public static double median(List<Double> xs) {
        if (xs.isEmpty()) {
            return 0;
        }
        List<Double> s = new ArrayList<>(xs);
        s.sort(Double::compareTo);
        int n = s.size();
        return n % 2 == 1 ? s.get(n / 2) : (s.get(n / 2 - 1) + s.get(n / 2)) / 2.0;
    }

    public static double p95(List<Double> xs) {
        if (xs.isEmpty()) {
            return 0;
        }
        List<Double> s = new ArrayList<>(xs);
        s.sort(Double::compareTo);
        int idx = (int) Math.ceil(s.size() * 0.95) - 1;
        return s.get(Math.max(0, Math.min(idx, s.size() - 1)));
    }
}
