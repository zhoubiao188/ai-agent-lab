package com.example.reconcile.util;

/**
 * 确定性随机数(SplitMix64)。
 *
 * <p>所有实验共用同一颗种子:哪一次迁移在查询时超时、哪一次会话的移交消息被重投,
 * 在策略之间必须完全一致。否则两档配置的差异里混进了"这次运气好"。
 */
public final class Rng {

    private Rng() {
    }

    /** SplitMix64 的一步混淆。相邻种子的首输出互不相关(Day 12 踩过的坑)。 */
    public static long mix(long z) {
        z += 0x9E3779B97F4A7C15L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    public static double of(long seed, long... parts) {
        long z = seed;
        for (long p : parts) {
            z = mix(z ^ (p * 0x9E3779B97F4A7C15L));
        }
        return (mix(z) >>> 11) * 0x1.0p-53;
    }

    /** 顺序版:生成工作负载时用,一次 next() 消耗一个状态。 */
    public static final class Stream {
        private long state;

        public Stream(long seed) {
            this.state = seed;
        }

        public double next() {
            state += 0x9E3779B97F4A7C15L;
            long z = state;
            z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
            z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
            z = z ^ (z >>> 31);
            return (z >>> 11) * 0x1.0p-53;
        }
    }
}
