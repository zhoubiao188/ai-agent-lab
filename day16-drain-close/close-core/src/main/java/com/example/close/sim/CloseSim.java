package com.example.close.sim;

import com.example.close.domain.Rule;
import com.example.close.domain.Shape;
import com.example.close.domain.Verdict;
import com.example.close.util.Rng;
import com.example.close.util.Stats;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 表 1:六档判空口径 × 1,000 个待回收版本。
 *
 * <p>每个待回收版本恰好带着一笔「最后的在途调用」,形态按 {@link Shape} 的权重分层抽样。
 * 六档口径面对的是同一批版本、同一组时间参数,唯一变化的是「判空时看了哪几本账」。
 */
public final class CloseSim {

    public static final long SEED = 20261227L;
    public static final int EPISODES = 1000;
    /** 30 天还没关掉就算超期挂死。 */
    public static final double HORIZON = 30 * 86400.0;
    /** 重放器发现租约过期。 */
    public static final double REAPER = 60;
    /** 对账本里没有终态凭据的调用做同键重放(重放器之后 60s + 2s 往返)。 */
    public static final double REPLAY_AT = 122;
    /** G3 的两次对账查询:封口后 1h、7h(+60s 重放器)。 */
    public static final double RECON_1 = 3660;
    public static final double RECON_2 = 25260;
    /** G5 的最后一道:全部结清后再静默 24 小时。 */
    public static final double QUIET = 86400;

    private static final Shape[] STRAT = stratify();

    private CloseSim() {
    }

    private static Shape[] stratify() {
        List<Shape> list = new ArrayList<>();
        for (Shape s : Shape.values()) {
            for (int k = 0; k < s.weight(); k++) {
                list.add(s);
            }
        }
        return list.toArray(new Shape[0]);
    }

    /** 第 i 个版本的在途形态(1,000 个版本 = 10 轮 × 100 个分层槽位)。 */
    public static Shape shapeOf(int i) {
        return STRAT[i % STRAT.length];
    }

    /**
     * 一个版本的全部时间参数(秒,从封口 t=0 起算)。
     *
     * <p>同一个 i 在六档口径下拿到的是同一组数,只用到与形态相关的那几个字段。
     */
    public record Timing(double pick, double work, double finish,
                         double landZombie, double landUnknown, double landX,
                         double exec, double cbDelay, boolean cbLost) {

        /** 排队中的调用:被取走 + 执行完 = 拿到终态。 */
        public double queuedFinish() {
            return pick + work;
        }

        /** 回调正常到达的时刻。 */
        public double callbackAt() {
            return exec + cbDelay;
        }
    }

    public record Outcome(Shape shape, Rule rule, Verdict verdict, double closeSec, double missedAt, String missedForm) {
        public boolean closed() {
            return verdict != Verdict.HUNG;
        }
    }

    public record MatrixRow(String code, String name, String adds, String miss,
                            int premature, int safe, int hung,
                            double meanSec, double p95Sec, String forms) {
    }

    public record ReplayResult(String shape, String shapeLabel, String rule, String ruleLabel,
                               String verdict, String verdictLabel, double closeSec, String closeText,
                               double missedAt, String missedText, String missedForm, List<String> trace) {
    }

    // ------------------------------------------------------------------ 时间参数

    /** 分段均匀抽样:weights 之和为 1,第 k 段落在 (lo[k], hi[k]] 内按比例取值。 */
    static double pick(double u, double[] weights, double[] lo, double[] hi) {
        double acc = 0;
        for (int k = 0; k < weights.length; k++) {
            double next = acc + weights[k];
            if (u < next || k == weights.length - 1) {
                double local = (u - acc) / weights[k];
                local = Math.max(0, Math.min(1, local));
                return lo[k] + local * (hi[k] - lo[k]);
            }
            acc = next;
        }
        return hi[hi.length - 1];
    }

    public static Timing draw(int i) {
        double pick = 10 + Rng.of(SEED, i, 1) * 590;                 // 10..600s 被取走
        double work = 1 + Rng.of(SEED, i, 2) * 299;                  // 1..300s 执行
        double finish = 5 + Rng.of(SEED, i, 3) * 1795;               // 5..1800s 执行完
        // 僵尸落地:35% 1~6h,35% 6~24h,20% 1~3d,7% 3~7d,3% 7~30d
        double landZombie = pick(Rng.of(SEED, i, 4),
                new double[]{0.35, 0.35, 0.20, 0.07, 0.03},
                new double[]{3600, 21600, 86400, 259200, 604800},
                new double[]{21600, 86400, 259200, 604800, 2592000});
        // 待对账落账:70% 1min~1h,25% 1~6h,5% 6~24h
        double landUnknown = pick(Rng.of(SEED, i, 5),
                new double[]{0.70, 0.25, 0.05},
                new double[]{60, 3600, 21600},
                new double[]{3600, 21600, 86400});
        // 异步调用执行:70% 1min~1h,25% 1~4h,5% 4~12h
        double exec = pick(Rng.of(SEED, i, 6),
                new double[]{0.70, 0.25, 0.05},
                new double[]{60, 3600, 14400},
                new double[]{3600, 14400, 43200});
        double cbDelay = 1 + Rng.of(SEED, i, 7) * 59;                // 回调 1..60s 到达
        boolean cbLost = Rng.of(SEED, i, 8) < 0.10;                  // 10% 回调永久丢失
        // 账外调用落地:30% 1min~1h,30% 1~6h,25% 6~24h,15% 1~7d
        double landX = pick(Rng.of(SEED, i, 9),
                new double[]{0.30, 0.30, 0.25, 0.15},
                new double[]{60, 3600, 21600, 86400},
                new double[]{3600, 21600, 86400, 604800});
        return new Timing(pick, work, finish, landZombie, landUnknown, landX, exec, cbDelay, cbLost);
    }

    // ------------------------------------------------------------------ 评估

    public static Outcome eval(int i, Shape s, Rule r) {
        Timing t = draw(i);
        if (r == Rule.G5_INTENT) {
            // 写前意图:受理与记账同一个本地事务,账外调用不可能存在;
            // 其余与 G4 相同,结清后再静默 24h。
            Outcome g4 = eval0(t, s, Rule.G4_LEDGER);
            return new Outcome(s, r, Verdict.SAFE, g4.closeSec() + QUIET, 0, null);
        }
        return eval0(t, s, r);
    }

    private static Outcome eval0(Timing t, Shape s, Rule r) {
        return switch (s) {
            case K0_DONE -> new Outcome(s, r, Verdict.SAFE, 0, 0, null);
            case K1_QUEUED -> {
                if (r == Rule.G0_QUEUE) {
                    // 队列里一取走就判空,可那会儿它刚进执行中
                    yield new Outcome(s, r, Verdict.PREMATURE, t.pick(), t.queuedFinish(), Shape.K2_RUNNING.label());
                }
                yield new Outcome(s, r, Verdict.SAFE, t.queuedFinish(), 0, null);
            }
            case K2_RUNNING -> r == Rule.G0_QUEUE
                    ? new Outcome(s, r, Verdict.PREMATURE, 0, t.finish(), s.label())
                    : new Outcome(s, r, Verdict.SAFE, t.finish(), 0, null);
            case K3_ZOMBIE -> evalUncertain(s, r, t.landZombie());
            case K4_UNKNOWN -> evalUncertain(s, r, t.landUnknown());
            case K5_CALLBACK -> evalCallback(t, s, r);
            case K6_UNRECORDED -> new Outcome(s, r, Verdict.PREMATURE, 0, t.landX(), s.label());
        };
    }

    /** 僵尸执行与待对账:G0/G1/G2 都看不见它;G3 两次查询;G4 同键重放定案。 */
    private static Outcome evalUncertain(Shape s, Rule r, double land) {
        if (r == Rule.G3_RECONCILE) {
            if (land <= RECON_2) {
                return new Outcome(s, r, Verdict.SAFE, land <= RECON_1 ? RECON_1 : RECON_2, 0, null);
            }
            return new Outcome(s, r, Verdict.PREMATURE, RECON_2, land, s.label());
        }
        if (r == Rule.G4_LEDGER) {
            return new Outcome(s, r, Verdict.SAFE, REPLAY_AT, 0, null);
        }
        return new Outcome(s, r, Verdict.PREMATURE, 0, land, s.label());
    }

    private static Outcome evalCallback(Timing t, Shape s, Rule r) {
        if (r == Rule.G0_QUEUE || r == Rule.G1_LEASE) {
            return new Outcome(s, r, Verdict.PREMATURE, 0, t.cbLost() ? t.exec() : t.callbackAt(), s.label());
        }
        // 只要账本里记着这一笔,G4 就不等回调:同键重放立刻拿到终态凭据
        if (r == Rule.G4_LEDGER) {
            return new Outcome(s, r, Verdict.SAFE, REPLAY_AT, 0, null);
        }
        if (!t.cbLost()) {
            return new Outcome(s, r, Verdict.SAFE, t.callbackAt(), 0, null);
        }
        // 回调永久丢失:只剩对账查询或同键重放能给出终态
        if (r == Rule.G2_CALLBACK) {
            return new Outcome(s, r, Verdict.HUNG, HORIZON, t.exec(), s.label());
        }
        if (t.exec() <= RECON_2) {
            return new Outcome(s, r, Verdict.SAFE, t.exec() <= RECON_1 ? RECON_1 : RECON_2, 0, null);
        }
        return new Outcome(s, r, Verdict.PREMATURE, RECON_2, t.exec(), s.label());
    }

    // ------------------------------------------------------------------ 表 1

    public static List<MatrixRow> matrix() {
        List<MatrixRow> rows = new ArrayList<>();
        for (Rule r : Rule.values()) {
            int premature = 0;
            int safe = 0;
            int hung = 0;
            Map<Shape, Integer> misses = new EnumMap<>(Shape.class);
            List<Double> closed = new ArrayList<>();
            for (int i = 0; i < EPISODES; i++) {
                Outcome o = eval(i, shapeOf(i), r);
                switch (o.verdict()) {
                    case SAFE -> safe++;
                    case PREMATURE -> {
                        premature++;
                        misses.merge(o.shape(), 1, Integer::sum);
                    }
                    case HUNG -> hung++;
                }
                if (o.closed()) {
                    closed.add(o.closeSec());
                }
            }
            StringBuilder forms = new StringBuilder();
            for (Map.Entry<Shape, Integer> e : misses.entrySet()) {
                if (forms.length() > 0) {
                    forms.append(" · ");
                }
                forms.append(e.getKey().name(), 0, 2).append(" ").append(e.getValue());
            }
            rows.add(new MatrixRow(r.code(), r.label(), r.adds(), r.misses(),
                    premature, safe, hung,
                    Stats.round(Stats.mean(closed)), Stats.round(Stats.p95(closed)),
                    forms.toString()));
        }
        return rows;
    }

    // ------------------------------------------------------------------ 交互回放

    /** 把一个版本 × 一档口径的完整过程讲出来:世界线、口径看到什么、何时关闭、关后有没有事件。 */
    public static ReplayResult replay(int i, Shape s, Rule r) {
        Timing t = draw(i);
        Outcome o = eval(i, s, r);
        List<String> out = new ArrayList<>();
        out.add("封口 t=0 · 最后一笔在途调用:" + s.name().substring(0, 2) + " " + s.label());
        switch (s) {
            case K0_DONE -> out.add("经过:调用已拿到终态并落库,封口后不会再有任何事件");
            case K1_QUEUED -> {
                out.add("经过:t=0 还在队列里(队列长度 1)");
                out.add("经过:t=" + fmt(t.pick()) + " 被取走,进入执行中(租约有效)");
                out.add("经过:t=" + fmt(t.queuedFinish()) + " 拿到终态并落库");
            }
            case K2_RUNNING -> {
                out.add("经过:t=0 正在执行,租约有效、心跳在续");
                out.add("经过:t=" + fmt(t.finish()) + " 拿到终态并落库");
            }
            case K3_ZOMBIE -> {
                out.add("经过:t=0 租约已过期、心跳已停;队列和租约表里都看不到它");
                out.add("经过:t=" + fmt(REAPER) + " 重放器发现租约过期 → 移入「未决对账」");
                out.add("真相:t=" + fmt(t.landZombie()) + " 卡住的线程苏醒,带着原幂等键在通道落地扣款");
            }
            case K4_UNKNOWN -> {
                out.add("经过:t=0 回执超时;队列和租约表里都没有它,挂在「未决对账」");
                out.add("真相:t=" + fmt(t.landUnknown()) + " 通道落账;结算文件最晚 T+1 才给出终态");
            }
            case K5_CALLBACK -> {
                out.add("经过:t=0 通道已受理,「等回调」计数 +1");
                out.add("真相:t=" + fmt(t.exec()) + " 通道执行;"
                        + (t.cbLost() ? "回调永久丢失(只剩对账查询能给出终态)"
                        : "t=" + fmt(t.callbackAt()) + " 回调到达"));
            }
            case K6_UNRECORDED -> {
                out.add("经过:t=0 受理之后、写账本之前进程崩了:队列 / 租约 / 账本里全都没有它");
                out.add("真相:t=" + fmt(t.landX()) + " 它以 pay-v1:auto 的键在通道落地扣款,只有前缀扫键看得见");
            }
        }

        boolean hiddenFromLease = s == Shape.K3_ZOMBIE || s == Shape.K4_UNKNOWN || s == Shape.K6_UNRECORDED;
        switch (r) {
            case G0_QUEUE -> out.add("口径 G0(队列判空):" + (s == Shape.K1_QUEUED
                    ? "队列在 t=" + fmt(o.closeSec()) + " 变空"
                    : "封口时队列就是空的,t=0 直接判空") + " → 关闭排空通道");
            case G1_LEASE -> out.add("口径 G1(队列 + 租约):" + (hiddenFromLease || s == Shape.K5_CALLBACK
                    ? "租约表里没有它,t=0 就「零租约」→ 关闭排空通道"
                    : "t=" + fmt(o.closeSec()) + " 租约表归零、队列为空 → 关闭排空通道"));
            case G2_CALLBACK -> {
                if (o.verdict() == Verdict.HUNG) {
                    out.add("口径 G2(再等回调):回调永久丢失 →「等回调」计数永远不是 0 → 30 天了仍不敢关");
                } else {
                    out.add("口径 G2(再等回调):" + (o.closeSec() == 0
                            ? "「等回调」计数本来就是 0,t=0 判空 → 关闭排空通道"
                            : "t=" + fmt(o.closeSec()) + " 回调归零,队列与租约也都为空 → 关闭排空通道"));
                }
            }
            case G3_RECONCILE -> {
                if (o.verdict() == Verdict.HUNG) {
                    out.add("口径 G3(未决对账):查通道两次 → 未决清零 → t=" + fmt(o.closeSec()) + " 关闭排空通道");
                } else if (o.verdict() == Verdict.SAFE) {
                    out.add("口径 G3(未决对账):t=" + fmt(RECON_1) + "、t=" + fmt(RECON_2) + " 各查一次通道,未决清零 → 分别在 t="
                            + fmt(o.closeSec()) + " 关闭排空通道");
                } else {
                    out.add("口径 G3(未决对账):t=" + fmt(RECON_1) + " 第 1 次查 → 查无此单;t=" + fmt(RECON_2)
                            + " 第 2 次查 → 仍查无此单,判失败、未决清零 → 关闭排空通道");
                }
            }
            case G4_LEDGER -> {
                if (o.verdict() == Verdict.PREMATURE) {
                    out.add("口径 G4(逐笔销账):覆盖账本里根本没有这一笔(账外)→ 未结清单为空 → t=0 关闭排空通道");
                } else if (s == Shape.K3_ZOMBIE || s == Shape.K4_UNKNOWN || s == Shape.K5_CALLBACK) {
                    out.add("口径 G4(逐笔销账):t=" + fmt(REPLAY_AT) + " 对账本里没有终态凭据的单做同键重放 → 通道给出终态凭据 → 关闭排空通道");
                } else {
                    out.add("口径 G4(逐笔销账):在途那笔在 t=" + fmt(o.closeSec()) + " 自然拿到终态凭据,账本清零 → 关闭排空通道");
                }
            }
            case G5_INTENT -> out.add("口径 G5(写前意图 + 逐笔销账):受理与记账同一事务,账外不存在;"
                    + "t=" + fmt(o.closeSec() - QUIET) + " 账本清零,再静默 24h 无新事件 → 关闭排空通道");
        }

        if (o.verdict() == Verdict.SAFE) {
            out.add("→ 安全关闭(t=" + fmt(o.closeSec()) + ",从封口起 " + fmt(o.closeSec()) + ")");
        } else if (o.verdict() == Verdict.PREMATURE) {
            out.add("→ 误关:关闭之后,t=" + fmt(o.missedAt()) + " 仍有未结清事件落地(" + o.missedForm() + ")");
        } else {
            out.add("→ 超期挂死:30 天内没有等到归零,通道仍挂着");
        }

        return new ReplayResult(s.name(), s.label(), r.name(), r.label(),
                o.verdict().name(), o.verdict().label(), o.closeSec(), fmt(o.closeSec()),
                o.missedAt(), o.missedAt() > 0 ? fmt(o.missedAt()) : "—", o.missedForm() == null ? "—" : o.missedForm(),
                out);
    }

    /** 把秒数写成 31s / 4.1min / 1.2h / 2.3d。 */
    public static String fmt(double sec) {
        if (sec < 60) {
            return Math.round(sec) + "s";
        }
        if (sec < 3600) {
            return String.format(Locale.ROOT, "%.1fmin", sec / 60.0);
        }
        if (sec < 86400) {
            return String.format(Locale.ROOT, "%.1fh", sec / 3600.0);
        }
        return String.format(Locale.ROOT, "%.1fd", sec / 86400.0);
    }

    // ------------------------------------------------------------------ 文本

    public static String formatMatrix(List<MatrixRow> rows) {
        StringBuilder sb = new StringBuilder();
        sb.append("\n=== 表1 六档判空口径 × 1,000 个待回收版本 ===\n");
        sb.append(String.format(Locale.ROOT, "%-4s %-30s %6s %6s %6s %10s %10s  %s%n",
                "口径", "看了哪几本账", "误关", "安全", "挂死", "平均关闭", "p95关闭", "误关漏掉的形态"));
        for (MatrixRow r : rows) {
            sb.append(String.format(Locale.ROOT, "%-4s %-30s %6d %6d %6d %10s %10s  %s%n",
                    r.code(), r.name(), r.premature(), r.safe(), r.hung(),
                    fmt(r.meanSec()), fmt(r.p95Sec()), r.forms()));
        }
        return sb.toString();
    }

    /** 只要一次运行,把四张表都打出来(测试与命令行共用)。 */
    public static void main(String[] args) {
        System.out.print(formatMatrix(matrix()));
        System.out.print(SealSim.format(SealSim.rows()));
        System.out.print(QuietSim.format(QuietSim.rows()));
        System.out.print(TombstoneSim.format(TombstoneSim.rows()));
    }
}
