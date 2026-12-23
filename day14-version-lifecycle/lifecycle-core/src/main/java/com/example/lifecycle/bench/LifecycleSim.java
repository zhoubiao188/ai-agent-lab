package com.example.lifecycle.bench;

import com.example.lifecycle.cache.ChainCache;
import com.example.lifecycle.policy.MigrationMode;
import com.example.lifecycle.policy.Policy;
import com.example.lifecycle.util.Stats;
import com.example.lifecycle.workload.VersionCatalog;
import com.example.lifecycle.workload.Workload;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * 生命周期模拟器:拿 Day 13 的世界(6,000 活会话、会话钉版本、链式前缀缓存),
 * 回答 Day 13 结尾留下的问题 —— <b>钉住的版本,什么时候可以回收。</b>
 *
 * <p>时间粒度是小时,一共 90 天,前 30 天预热、后 60 天记账。回合流只生成一次
 * ({@link Workload}),所有策略回放同一份流,差异只来自策略本身。
 *
 * <p>每个会话有两个时钟,不能混:
 * <ul>
 *   <li><b>lastTurn</b> —— 用户最后一次说话。空闲过期(TTL)看它,只有用户回合能续。</li>
 *   <li><b>lastLease</b> —— 租约最后一次续期。后台的预热/迁移调用也会续租约,
 *       但它不是用户说话,不能把空闲过期往后推 —— 否则已结束的会话会被
 *       每 3 天搬一次家、永远不死。</li>
 * </ul>
 *
 * <p>每个版本维护两样东西:是否还活着(alive),以及<b>租约有效的 pin 数</b>
 * (activePins)。被 TTL 杀掉的会话,pin 归零;租约过期的会话,pin 还在
 * (它回来时还能接着用),只是不再保护这个版本不被回收。
 */
public final class LifecycleSim {

    /** 版本被取代超过 7 天还活着,算一天"僵尸版本·天"。 */
    public static final int ZOMBIE_AFTER_HOURS = 7 * 24;
    public static final int MEASURE_DAYS = Workload.DAYS - Workload.WARMUP_DAYS;
    public static final int MEASURE_HOURS = MEASURE_DAYS * 24;
    private static final long CACHE_TOKENS = 64_000_000L;

    private LifecycleSim() {
    }

    /** 版本台账:一个版本从发布到回收的一生。下标 1..V,0 空着。 */
    public static final class Trace {
        public final LifecycleRow row;
        public final int[] releasedHour;
        public final int[] peakPins;
        public final int[] migratedOut;
        public final int[] firstZeroHour;
        public final int[] lastActiveHour;
        public final int[] reclaimedHour;

        Trace(LifecycleRow row, int[] releasedHour, int[] peakPins, int[] migratedOut,
              int[] firstZeroHour, int[] lastActiveHour, int[] reclaimedHour) {
            this.row = row;
            this.releasedHour = releasedHour;
            this.peakPins = peakPins;
            this.migratedOut = migratedOut;
            this.firstZeroHour = firstZeroHour;
            this.lastActiveHour = lastActiveHour;
            this.reclaimedHour = reclaimedHour;
        }

        public int versions() {
            return releasedHour.length - 1;
        }

        /** 回收延迟(小时):版本最后一次有有效 pin,到它被回收。没被回收的版本不计。 */
        public List<Double> reclaimDelays() {
            List<Double> out = new ArrayList<>();
            for (int v = 1; v <= versions(); v++) {
                if (reclaimedHour[v] >= 0 && lastActiveHour[v] >= 0) {
                    out.add((double) (reclaimedHour[v] - lastActiveHour[v]));
                }
            }
            return out;
        }
    }

    public static LifecycleRow run(Policy p) {
        return new Run(p).execute().row;
    }

    public static Trace trace(Policy p) {
        return new Run(p).execute();
    }

    private static final class Run {
        final Policy p;
        final Workload.Data w;
        final int n;
        final int vmax = Workload.VERSIONS;
        final int hours = Workload.HOURS;
        final int ttl;
        final int maxLife;
        final int lease;
        final boolean eagerLife;

        final int[] pin;
        final int[] createdHour;
        final int[] lastTurn;
        final int[] lastLease;
        final int[] hist;
        final int[] epoch;
        final boolean[] leaseCounted;

        final boolean[] alive;
        final int[] activePins;
        final int[] zeroSince;
        final int[] firstZeroHour;
        final int[] lastActiveHour;
        final int[] reclaimedHour;
        final int[] peakPins;
        final int[] migratedOut;

        final List<Integer>[] due;
        final List<Integer>[] ttlDue;
        final List<Integer>[] leaseDue;
        final ChainCache cache = new ChainCache(CACHE_TOKENS);

        // 记账(只统计后 60 天)
        long turnsM;
        long totalTokensM;
        long cachedTokensM;
        double costM;
        double extraM;
        int migrationsM;
        int wastedM;
        int coldStartsM;
        int misReclaimsM;
        int warmupCallsM;
        long keptM;
        long lostM;
        int peakVersions;
        long aliveHours;
        long zombieHours;

        @SuppressWarnings("unchecked")
        Run(Policy p) {
            this.p = p;
            this.w = Workload.sessions();
            this.n = w.specs.size();
            this.ttl = p.idleTtlHours();
            this.maxLife = p.maxLifetimeHours();
            this.lease = p.leaseHours();
            this.eagerLife = maxLife > 0 && !p.lazy();

            this.pin = new int[n];
            this.createdHour = new int[n];
            this.lastTurn = new int[n];
            this.lastLease = new int[n];
            this.hist = new int[n];
            this.epoch = new int[n];
            this.leaseCounted = new boolean[n];

            this.alive = new boolean[vmax + 1];
            this.activePins = new int[vmax + 1];
            this.zeroSince = new int[vmax + 1];
            this.firstZeroHour = new int[vmax + 1];
            this.lastActiveHour = new int[vmax + 1];
            this.reclaimedHour = new int[vmax + 1];
            this.peakPins = new int[vmax + 1];
            this.migratedOut = new int[vmax + 1];
            Arrays.fill(zeroSince, -1);
            Arrays.fill(firstZeroHour, -1);
            Arrays.fill(lastActiveHour, -1);
            Arrays.fill(reclaimedHour, -1);

            this.due = new List[hours + 1];
            this.ttlDue = new List[hours + 1];
            this.leaseDue = new List[hours + 1];
            for (int h = 0; h <= hours; h++) {
                due[h] = new ArrayList<>();
                ttlDue[h] = new ArrayList<>();
                leaseDue[h] = new ArrayList<>();
            }
        }

        Trace execute() {
            for (int h = 0; h < hours; h++) {
                boolean measured = h >= Workload.WARMUP_HOURS;
                int vNow = Workload.versionAt(h);

                // 0、0 点整发布新版本
                if (h % 24 == 0) {
                    alive[vNow] = true;
                }

                // 1、空闲过期:超过 TTL 没说话的会话,Redis 里已经没了
                if (ttl > 0) {
                    for (int s : ttlDue[h]) {
                        if (pin[s] > 0 && lastTurn[s] + ttl + 1 == h) {
                            if (leaseCounted[s]) {
                                activePins[pin[s]]--;
                                leaseCounted[s] = false;
                            }
                            pin[s] = 0;
                        }
                    }
                }
                // 2、租约过期:会话还在,但它不再保护这个版本了
                if (lease > 0) {
                    for (int s : leaseDue[h]) {
                        if (pin[s] > 0 && leaseCounted[s] && lastLease[s] + lease + 1 == h) {
                            activePins[pin[s]]--;
                            leaseCounted[s] = false;
                        }
                    }
                }

                // 3、新会话出生:第一次提问时才创建会话,钉住当时的最新版本
                for (int s : w.bornAt[h]) {
                    attach(s, vNow, h, true);
                }

                // 4、立即迁移:到期就搬,不等下一个回合(搬完还要在后台预热一次)
                if (eagerLife) {
                    for (int s : due[h]) {
                        if (pin[s] > 0 && createdHour[s] + maxLife == h) {
                            if (vNow != pin[s]) {
                                migrate(s, vNow, h, measured, false);
                                double c = call(s, pin[s], false);
                                if (measured) {
                                    extraM += c;
                                    warmupCallsM++;
                                    int[] th = w.specs.get(s).turnHours;
                                    if (th[th.length - 1] < h) {
                                        wastedM++;
                                    }
                                }
                            } else {
                                createdHour[s] = h;
                                if (h + maxLife < hours) {
                                    due[h + maxLife].add(s);
                                }
                            }
                        }
                    }
                }

                // 5、GC:决定哪些版本可以回收(回滚窗口、宽限期、有效 pin 数)
                for (int v = 1; v <= vmax; v++) {
                    if (!alive[v]) {
                        continue;
                    }
                    if (activePins[v] > 0) {
                        zeroSince[v] = -1;
                        lastActiveHour[v] = h;
                        if (activePins[v] > peakPins[v]) {
                            peakPins[v] = activePins[v];
                        }
                    } else {
                        if (zeroSince[v] < 0) {
                            zeroSince[v] = h;
                        }
                        if (firstZeroHour[v] < 0) {
                            firstZeroHour[v] = h;
                        }
                    }
                    boolean rollbackProtected = p.rollbackHours() > 0 && v < vmax
                            && h < Workload.releasedHour(v + 1) + p.rollbackHours();
                    if (p.gc() && activePins[v] == 0 && zeroSince[v] >= 0
                            && h - zeroSince[v] >= p.graceHours() && !rollbackProtected) {
                        alive[v] = false;
                        reclaimedHour[v] = h;
                    }
                }

                // 6、这一小时的回合
                int[] bucket = w.atHour[h];
                for (int i = 0; i < bucket.length; i++) {
                    int s = bucket[i];
                    boolean attached = false;

                    if (pin[s] == 0) {
                        // 会话被 TTL 杀过,用户又回来了:新会话、冷启动、失忆
                        if (measured) {
                            coldStartsM++;
                        }
                        attach(s, vNow, h, true);
                        hist[s] = 0;
                        attached = true;
                    } else if (!alive[pin[s]]) {
                        // 版本已经被回收,这一轮却还报着老版本号:410,强制迁移
                        if (measured) {
                            misReclaimsM++;
                        }
                        migrate(s, vNow, h, measured, true);
                        attached = true;
                    } else if (maxLife > 0 && h - createdHour[s] >= maxLife) {
                        // 到达最长寿命:惰性迁移(立即迁移的在上一步已经搬完了)
                        if (vNow != pin[s]) {
                            migrate(s, vNow, h, measured, true);
                            attached = true;
                        } else {
                            createdHour[s] = h;
                            if (eagerLife && h + maxLife < hours) {
                                due[h + maxLife].add(s);
                            }
                        }
                    }

                    if (!attached) {
                        renew(s, h);
                    }

                    double c = call(s, pin[s], measured);
                    if (measured) {
                        costM += c;
                    }
                    hist[s] = Math.min(5000, hist[s] + 460);
                }

                // 7、这一小时结束后,版本台账
                if (measured) {
                    int aliveNow = 0;
                    for (int v = 1; v <= vmax; v++) {
                        if (alive[v]) {
                            aliveNow++;
                            aliveHours++;
                            if (h - Workload.releasedHour(v) > ZOMBIE_AFTER_HOURS) {
                                zombieHours++;
                            }
                        }
                    }
                    if (aliveNow > peakVersions) {
                        peakVersions = aliveNow;
                    }
                }
            }
            return buildTrace();
        }

        void scheduleLease(int s, int h) {
            if (lease > 0 && h + lease + 1 < hours) {
                leaseDue[h + lease + 1].add(s);
            }
        }

        void scheduleTtl(int s, int h) {
            if (ttl > 0 && h + ttl + 1 < hours) {
                ttlDue[h + ttl + 1].add(s);
            }
        }

        /**
         * 把会话挂到一个新版本上:释放旧 pin、pin 住新版本、重置寿命与租约。
         * userActivity=false 表示这是后台迁移的附着,不刷新用户空闲计时。
         */
        void attach(int s, int v, int h, boolean userActivity) {
            if (pin[s] > 0 && leaseCounted[s]) {
                activePins[pin[s]]--;
            }
            pin[s] = v;
            activePins[v]++;
            leaseCounted[s] = true;
            lastLease[s] = h;
            createdHour[s] = h;
            epoch[s]++;
            scheduleLease(s, h);
            if (userActivity) {
                lastTurn[s] = h;
                scheduleTtl(s, h);
            }
            if (eagerLife && h + maxLife < hours) {
                due[h + maxLife].add(s);
            }
        }

        /** 普通用户回合:续租、延后空闲过期。 */
        void renew(int s, int h) {
            if (!leaseCounted[s]) {
                activePins[pin[s]]++;
                leaseCounted[s] = true;
            }
            lastLease[s] = h;
            lastTurn[s] = h;
            scheduleLease(s, h);
            scheduleTtl(s, h);
        }

        /** 把会话从旧版本搬到 vNow:硬切丢历史,检查点把历史压成 800 token 摘要。 */
        void migrate(int s, int vNow, int h, boolean measured, boolean userActivity) {
            int oldHist = hist[s];
            boolean checkpoint = p.migration() == MigrationMode.CHECKPOINT && oldHist > 0;
            int newHist = checkpoint ? Math.min(oldHist, Pricing.CHECKPOINT_TOKENS) : 0;
            if (measured) {
                migrationsM++;
                migratedOut[pin[s]]++;
                keptM += newHist;
                lostM += oldHist - newHist;
                if (checkpoint) {
                    extraM += Pricing.summaryCost(oldHist);
                }
            }
            attach(s, vNow, h, userActivity);
            hist[s] = newHist;
        }

        /** 发一轮请求,返回这一轮的钱。measured 时顺手记账。 */
        double call(int s, int v, boolean measured) {
            Chain chain = new Chain(cache);
            chain.seg("f:" + VersionCatalog.frozenDigest(v), Pricing.FROZEN_TOKENS);
            chain.seg("s:" + s + "@" + v + "#" + epoch[s], Pricing.SUBSET_TOKENS);
            chain.seg("ver:v" + v, Pricing.VERSION_TAG_TOKENS);
            chain.seg("sys", Pricing.SYSTEM_TOKENS);
            chain.seg("y:" + s + "#" + epoch[s], hist[s]);
            int cached = chain.cached;
            int total = Pricing.turnTokens(hist[s]);
            int uncached = total - cached;
            double c = Pricing.cost(uncached, cached);
            if (measured) {
                turnsM++;
                totalTokensM += total;
                cachedTokensM += cached;
            }
            return c;
        }

        Trace buildTrace() {
            double totalCostM = costM + extraM;
            double costPer1k = turnsM == 0 ? 0 : totalCostM * 1000.0 / turnsM;
            double extraPer1k = turnsM == 0 ? 0 : extraM * 1000.0 / turnsM;
            double tokenYuanPerDay = totalCostM / MEASURE_DAYS;
            double avgVersions = aliveHours / (double) MEASURE_HOURS;
            double holdPerDay = avgVersions * Pricing.HOLD_YUAN_PER_VERSION_DAY;
            double totalPerDay = tokenYuanPerDay + holdPerDay;
            double hitPct = totalTokensM == 0 ? 0 : 100.0 * cachedTokensM / totalTokensM;
            double ctxKept = (keptM + lostM) == 0 ? 0 : 100.0 * keptM / (keptM + lostM);

            LifecycleRow row = new LifecycleRow(
                    p.name(),
                    p.migrationLabel(),
                    (int) turnsM,
                    Stats.round(hitPct),
                    Stats.round(costPer1k),
                    Stats.round(extraPer1k),
                    Stats.round(tokenYuanPerDay),
                    Stats.round(holdPerDay),
                    Stats.round(totalPerDay),
                    peakVersions,
                    Stats.round(avgVersions),
                    Stats.round(aliveHours / 24.0),
                    Stats.round(zombieHours / 24.0),
                    migrationsM,
                    Stats.round(turnsM == 0 ? 0 : migrationsM * 1000.0 / turnsM),
                    wastedM,
                    coldStartsM,
                    misReclaimsM,
                    warmupCallsM,
                    Stats.round(ctxKept));

            int[] rel = new int[vmax + 1];
            for (int v = 1; v <= vmax; v++) {
                rel[v] = Workload.releasedHour(v);
            }
            return new Trace(row, rel, peakPins, migratedOut, firstZeroHour, lastActiveHour, reclaimedHour);
        }
    }

    /**
     * 一条前缀链(Day 13 同款)。第 i 段能不能命中,取决于第 0..i 段的字节
     * 是不是和上一次逐字节一样 —— 所以 key 是"前缀指纹 + 本段指纹"再哈希。
     */
    private static final class Chain {
        private final ChainCache cache;
        private String prefix = "";
        private int cached;
        private boolean broken;

        Chain(ChainCache cache) {
            this.cache = cache;
        }

        void seg(String key, int tokens) {
            prefix = mix(prefix, key);
            int hit = cache.access(prefix, tokens);
            if (hit > 0 && !broken) {
                cached += hit;
            } else {
                broken = true;
            }
        }

        private static String mix(String prefix, String key) {
            long h = 0xcbf29ce484222325L;
            for (int i = 0; i < prefix.length(); i++) {
                h = (h ^ prefix.charAt(i)) * 0x100000001b3L;
            }
            h = (h ^ '/') * 0x100000001b3L;
            for (int i = 0; i < key.length(); i++) {
                h = (h ^ key.charAt(i)) * 0x100000001b3L;
            }
            h ^= h >>> 33;
            h *= 0xff51afd7ed558ccdL;
            h ^= h >>> 33;
            return Long.toHexString(h);
        }
    }
}
