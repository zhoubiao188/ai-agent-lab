package com.example.toolrag.util;

/**
 * 确定性随机数。
 *
 * <p>不用 {@code new Random(seed + 977 * i)} —— java.util.Random 对相邻种子
 * 的第一个输出是相关的(实测 240 个种子落在 [0.42, 0.59]),会让"每轮独立播种"
 * 变成"每轮抽到同一个数"。这里用 SplitMix64 先混淆,再取 53 位尾数。
 */
public final class Rng {

    private Rng() {
    }

    public static long mix(long z) {
        z += 0x9E3779B97F4A7C15L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    /** 均匀分布 [0,1)。同一个 (seed, parts) 永远得到同一个数。 */
    public static double of(long seed, long... parts) {
        long z = seed;
        for (long p : parts) {
            z = mix(z ^ (p * 0x9E3779B97F4A7C15L));
        }
        return (mix(z) >>> 11) * 0x1.0p-53;
    }
}
