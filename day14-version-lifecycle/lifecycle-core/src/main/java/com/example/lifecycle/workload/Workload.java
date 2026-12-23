package com.example.lifecycle.workload;

import com.example.lifecycle.util.Rng;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * 固定工作负载:90 天、6,000 个活会话、每天 10,000 轮,其中前 30 天只用于预热。
 *
 * <p>做法是先生成<b>一条固定回合流</b>,再让每一种策略回放它。策略只能决定
 * "这个回合发生时,会话还在不在、钉在哪个版本、要付多少重建钱",不能决定
 * "谁来提问、什么时候提问" —— 否则两行数字不可比。
 *
 * <p>会话有三种命:短任务(93.5%,平均 8 轮)、中任务(5%,平均 60 轮)、
 * 长任务(1.5%,平均 150 轮)。这个 1.5% 是全文的引子:稳态下它们占了活会话的
 * 近两成,并且每一轮都在续租、都在钉住自己创建时的版本。
 *
 * <p>时间单位是小时。版本在每天 0 点发布:第 d 天(0 基)发布 v(d+1),共 90 版。
 */
public final class Workload {

    public static final int DAYS = 90;
    public static final int WARMUP_DAYS = 30;
    public static final int HOURS = DAYS * 24;
    public static final int WARMUP_HOURS = WARMUP_DAYS * 24;
    public static final int LIVE = 6000;
    public static final int VERSIONS = DAYS;
    public static final double TURN_PROB = 1.0 / 14.4;

    public static final int SHORT = 0;
    public static final int MID = 1;
    public static final int LONG = 2;
    public static final double P_SHORT = 0.935;
    public static final double P_MID = 0.05;
    public static final int MEAN_SHORT = 8;
    public static final int MEAN_MID = 60;
    public static final int MEAN_LONG = 150;

    public static final long SEED = 20261223L;

    private Workload() {
    }

    /** 第 hour 小时(0 基)的当前版本。 */
    public static int versionAt(int hour) {
        return Math.min(VERSIONS, hour / 24 + 1);
    }

    /** 版本 v 的发布时刻(小时)。 */
    public static int releasedHour(int version) {
        return (version - 1) * 24;
    }

    public static final class SessionSpec {
        public final int id;
        /** 第一次提问的小时。会话是在这一刻被创建的 —— 不是上一个会话结束的那一刻。 */
        public final int createdHour;
        /** 创建时的当前版本。钉住的就是它。 */
        public final int pinnedVersion;
        public final int kind;
        /** 所有提问的小时,严格递增。 */
        public final int[] turnHours;

        SessionSpec(int id, int kind, int[] turnHours) {
            this.id = id;
            this.kind = kind;
            this.createdHour = turnHours[0];
            this.pinnedVersion = versionAt(turnHours[0]);
            this.turnHours = turnHours;
        }
    }

    /** 生成结果:会话清单 + 按小时倒排的回合索引(策略回放时直接查)。 */
    public static final class Data {
        public final List<SessionSpec> specs;
        /** 每一小时发生的回合(会话下标)。 */
        public final int[][] atHour;
        /** 每一小时出生的会话(第一次提问)。 */
        public final int[][] bornAt;
        public final int[] turnsByHour;

        Data(List<SessionSpec> specs, int[][] atHour, int[][] bornAt, int[] turnsByHour) {
            this.specs = specs;
            this.atHour = atHour;
            this.bornAt = bornAt;
            this.turnsByHour = turnsByHour;
        }

        public int measuredTurns() {
            int n = 0;
            for (int h = WARMUP_HOURS; h < HOURS; h++) {
                n += turnsByHour[h];
            }
            return n;
        }
    }

    private static volatile Data cached;

    public static Data sessions() {
        Data d = cached;
        if (d == null) {
            synchronized (Workload.class) {
                if (cached == null) {
                    cached = generate();
                }
                d = cached;
            }
        }
        return d;
    }

    private static double finishProb(int kind) {
        return switch (kind) {
            case SHORT -> 1.0 / MEAN_SHORT;
            case MID -> 1.0 / MEAN_MID;
            default -> 1.0 / MEAN_LONG;
        };
    }

    private static int drawKind(Rng.Stream rng) {
        double u = rng.next();
        if (u < P_SHORT) {
            return SHORT;
        }
        return u < P_SHORT + P_MID ? MID : LONG;
    }

    private static final class Slot {
        int kind;
        int[] turns = new int[8];
        int n;

        void add(int h) {
            if (n == turns.length) {
                turns = Arrays.copyOf(turns, n * 2);
            }
            turns[n++] = h;
        }
    }

    private static Data generate() {
        Rng.Stream rng = new Rng.Stream(SEED);
        Slot[] live = new Slot[LIVE];
        for (int i = 0; i < LIVE; i++) {
            Slot s = new Slot();
            s.kind = drawKind(rng);
            live[i] = s;
        }
        List<SessionSpec> specs = new ArrayList<>(80_000);
        for (int h = 0; h < HOURS; h++) {
            for (int i = 0; i < LIVE; i++) {
                Slot s = live[i];
                if (rng.next() < TURN_PROB) {
                    s.add(h);
                    if (rng.next() < finishProb(s.kind)) {
                        if (s.n > 0) {
                            specs.add(new SessionSpec(specs.size(), s.kind, Arrays.copyOf(s.turns, s.n)));
                        }
                        Slot fresh = new Slot();
                        fresh.kind = drawKind(rng);
                        live[i] = fresh;
                    }
                }
            }
        }
        // 收尾:还没结束的会话把已发生的回合记下来
        for (Slot s : live) {
            if (s.n > 0) {
                specs.add(new SessionSpec(specs.size(), s.kind, Arrays.copyOf(s.turns, s.n)));
            }
        }

        int[] turnsByHour = new int[HOURS];
        for (SessionSpec sp : specs) {
            for (int h : sp.turnHours) {
                turnsByHour[h]++;
            }
        }
        int[][] atHour = new int[HOURS][];
        for (int h = 0; h < HOURS; h++) {
            atHour[h] = new int[turnsByHour[h]];
        }
        int[] fill = new int[HOURS];
        for (SessionSpec sp : specs) {
            for (int h : sp.turnHours) {
                atHour[h][fill[h]++] = sp.id;
            }
        }
        int[] bornCount = new int[HOURS];
        for (SessionSpec sp : specs) {
            bornCount[sp.createdHour]++;
        }
        int[][] bornAt = new int[HOURS][];
        for (int h = 0; h < HOURS; h++) {
            bornAt[h] = new int[bornCount[h]];
        }
        int[] bornFill = new int[HOURS];
        for (SessionSpec sp : specs) {
            bornAt[sp.createdHour][bornFill[sp.createdHour]++] = sp.id;
        }
        return new Data(specs, atHour, bornAt, turnsByHour);
    }
}
