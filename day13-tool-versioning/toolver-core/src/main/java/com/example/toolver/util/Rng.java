package com.example.toolver.util;

/**
 * 确定性随机数(SplitMix64)。
 *
 * <p>不用 {@code new Random(seed + i)}:java.util.Random 对相邻种子的第一个
 * 输出是相关的,会让"每次独立播种"变成"每次都抽到同一个数"。Day 12 已经被
 * 这个坑骗过一次,这里直接换成混淆过的哈希。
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

    public static int pick(long seed, int bound, long... parts) {
        if (bound <= 0) {
            return 0;
        }
        return (int) Math.floorMod((long) (of(seed, parts) * bound), bound);
    }
}
