package com.example.lifecycle.registry;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;

/**
 * 版本生命周期登记表:网关侧真正跑的那套规则(模拟器里那套规则的工程版)。
 *
 * <p>它要同时回答两个问题:
 * <ol>
 *   <li><b>admit</b>:一个带着 (sessionId, 版本号) 的请求能不能放进来?
 *       四种结果 —— 放行、版本没发布(409)、会话钉在别的版本(409)、
 *       版本已被回收(410,附带该迁到哪个版本)。</li>
 *   <li><b>gc</b>:哪些版本现在可以回收?回收要同时满足四个条件 ——
 *       <b>没有有效租约、没有在途请求、过了宽限期、出了回滚窗口</b>。</li>
 * </ol>
 *
 * <p>租约 = 会话对版本的"我还活着"声明。会话每发一轮就续一次(现在 + leaseHours)。
 * GC 看不到 HTTP 连接另一头的会话是否还在,它只能看租约 —— 这就是分布式下
 * 引用计数退化成租约的原因,也是"租约设多长"成为一个真问题的原因。
 */
public final class VersionLifecycleRegistry {

    public enum Status {
        /** 放行,租约已续期。 */
        OK,
        /** 版本号比已发布的最高版本还大(或还没发布)。 */
        VERSION_NOT_RELEASED,
        /** 会话已经钉在另一个版本上了(要换版本得显式迁移)。 */
        PINNED_TO_OTHER,
        /** 这个版本已经被回收了,会话要么迁移要么重开。 */
        RECLAIMED
    }

    public record Decision(Status status, int version, int pinnedVersion, long leaseExpireAt, String message) {
        public boolean ok() {
            return status == Status.OK;
        }

        public int httpStatus() {
            return switch (status) {
                case OK -> 200;
                case VERSION_NOT_RELEASED, PINNED_TO_OTHER -> 409;
                case RECLAIMED -> 410;
            };
        }
    }

    public record VersionState(int version, long releasedAt, int pinnedSessions, int activeLeases,
                               int inFlight, boolean alive, long reclaimableSince, long reclaimedAt) {
    }

    private final int graceHours;
    private final int rollbackHours;
    private final int leaseHours;
    private final long defaultClock;
    private long clock;

    private final NavigableMap<Integer, V> versions = new TreeMap<>();
    private final Map<String, Session> sessions = new HashMap<>();

    private static final class V {
        final int version;
        final long releasedAt;
        boolean alive = true;
        long zeroSince = -1;
        long reclaimedAt = -1;
        int activeLeases;
        int inFlight;

        V(int version, long releasedAt) {
            this.version = version;
            this.releasedAt = releasedAt;
        }
    }

    private static final class Session {
        final String id;
        int version;
        long leaseExpireAt;
        long lastSeen;
        /** 租约是否已经算作过期(过期时 activeLeases 已经减过 1,避免重复减)。 */
        boolean lapsed;

        Session(String id, int version, long leaseExpireAt, long lastSeen) {
            this.id = id;
            this.version = version;
            this.leaseExpireAt = leaseExpireAt;
            this.lastSeen = lastSeen;
        }
    }

    public VersionLifecycleRegistry(int graceHours, int rollbackHours, int leaseHours) {
        this(graceHours, rollbackHours, leaseHours, 0);
    }

    public VersionLifecycleRegistry(int graceHours, int rollbackHours, int leaseHours, long startHour) {
        this.graceHours = graceHours;
        this.rollbackHours = rollbackHours;
        this.leaseHours = leaseHours;
        this.clock = startHour;
        this.defaultClock = startHour;
    }

    public long clock() {
        return clock;
    }

    /** 把虚拟时钟往前拨到 hour(只前进不后退),同时让过期的租约失效。 */
    public void advanceTo(long hour) {
        if (hour > clock) {
            clock = hour;
        }
        expireLeases(clock);
    }

    /** 发布一个新版本。版本号必须严格递增。 */
    public void release(int version, long atHour) {
        Integer last = versions.isEmpty() ? null : versions.lastKey();
        if (last != null && version <= last) {
            throw new IllegalArgumentException("version must increase: " + version + " <= " + last);
        }
        versions.put(version, new V(version, atHour));
    }

    public boolean isReleased(int version) {
        return versions.containsKey(version);
    }

    public int latest() {
        return versions.isEmpty() ? 0 : versions.lastKey();
    }

    public boolean isAlive(int version) {
        V v = versions.get(version);
        return v != null && v.alive;
    }

    /**
     * 请求准入:会话第一次出现时钉版本;之后只认这个版本;版本被回收了返回 410。
     * 放行会续租约(now + leaseHours)。
     */
    public Decision admit(String sessionId, int declaredVersion, long nowHour) {
        advanceTo(nowHour);
        V v = versions.get(declaredVersion);
        if (v == null) {
            return new Decision(Status.VERSION_NOT_RELEASED, declaredVersion, 0, 0,
                    "version-not-released");
        }
        Session s = sessions.get(sessionId);
        if (s == null) {
            if (!v.alive) {
                return new Decision(Status.RECLAIMED, declaredVersion, 0, 0,
                        "version-reclaimed; migrate-to-v" + latest());
            }
            Session fresh = new Session(sessionId, declaredVersion, clock + leaseHours, clock);
            sessions.put(sessionId, fresh);
            v.activeLeases++;
            return new Decision(Status.OK, declaredVersion, declaredVersion, fresh.leaseExpireAt,
                    "pinned-to-v" + declaredVersion);
        }
        if (s.version != declaredVersion) {
            V held = versions.get(s.version);
            String why = held == null || held.alive ? "session-pinned-to-v" + s.version
                    : "session-pinned-to-reclaimed-v" + s.version + "; migrate-to-v" + latest();
            return new Decision(Status.PINNED_TO_OTHER, declaredVersion, s.version, s.leaseExpireAt, why);
        }
        if (!v.alive) {
            return new Decision(Status.RECLAIMED, declaredVersion, s.version, 0,
                    "version-reclaimed; migrate-to-v" + latest());
        }
        if (s.lapsed) {
            v.activeLeases++;
            s.lapsed = false;
        }
        s.leaseExpireAt = clock + leaseHours;
        s.lastSeen = clock;
        return new Decision(Status.OK, declaredVersion, declaredVersion, s.leaseExpireAt,
                "lease-renewed");
    }

    /** 在途请求:开始处理时占住版本,结束时释放。GC 不会回收还有在途请求的版本。 */
    public void beginRequest(String sessionId, int version) {
        Session s = sessions.get(sessionId);
        if (s != null && s.version == version) {
            V v = versions.get(version);
            if (v != null) {
                v.inFlight++;
            }
        }
    }

    public void endRequest(String sessionId, int version) {
        Session s = sessions.get(sessionId);
        if (s != null && s.version == version) {
            V v = versions.get(version);
            if (v != null && v.inFlight > 0) {
                v.inFlight--;
            }
        }
    }

    private void expireLeases(long now) {
        for (Session s : sessions.values()) {
            V v = versions.get(s.version);
            if (v != null && v.activeLeases > 0 && now >= s.leaseExpireAt && !s.lapsed) {
                v.activeLeases--;
                s.lapsed = true;
            }
        }
    }

    /**
     * 回收扫描。四个条件缺一不可:没有有效租约、没有在途请求、过了宽限期、出了回滚窗口。
     *
     * @return 本次被回收的版本号
     */
    public List<Integer> gc(long nowHour) {
        advanceTo(nowHour);
        List<Integer> out = new ArrayList<>();
        int newest = latest();
        for (V v : versions.values()) {
            if (!v.alive) {
                continue;
            }
            boolean protectedByRollback = rollbackHours > 0
                    && (v.version == newest || (v.version < newest
                    && nowHour < versions.get(v.version + 1).releasedAt + rollbackHours));
            if (v.activeLeases == 0 && v.inFlight == 0 && !protectedByRollback) {
                if (v.zeroSince < 0) {
                    v.zeroSince = nowHour;
                }
                if (nowHour - v.zeroSince >= graceHours) {
                    v.alive = false;
                    v.reclaimedAt = nowHour;
                    out.add(v.version);
                }
            } else {
                v.zeroSince = -1;
            }
        }
        return out;
    }

    /** 会话迁移:显式把会话改钉到新版本(只在旧版本已回收或运维手动迁移时用)。 */
    public boolean rebind(String sessionId, int newVersion, long nowHour) {
        advanceTo(nowHour);
        V nv = versions.get(newVersion);
        Session s = sessions.get(sessionId);
        if (nv == null || !nv.alive || s == null) {
            return false;
        }
        V old = versions.get(s.version);
        if (old != null && !s.lapsed && old.activeLeases > 0) {
            old.activeLeases--;
        }
        s.version = newVersion;
        s.lapsed = false;
        s.leaseExpireAt = clock + leaseHours;
        s.lastSeen = clock;
        nv.activeLeases++;
        return true;
    }

    public List<VersionState> versions() {
        List<VersionState> out = new ArrayList<>();
        for (V v : versions.values()) {
            int pinned = 0;
            for (Session s : sessions.values()) {
                if (s.version == v.version) {
                    pinned++;
                }
            }
            out.add(new VersionState(v.version, v.releasedAt, pinned, v.activeLeases, v.inFlight,
                    v.alive, v.zeroSince, v.reclaimedAt));
        }
        return out;
    }

    public Map<String, Object> stats() {
        Map<String, Object> m = new LinkedHashMap<>();
        int alive = 0;
        for (V v : versions.values()) {
            if (v.alive) {
                alive++;
            }
        }
        m.put("clock", clock);
        m.put("latest", latest());
        m.put("alive", alive);
        m.put("sessions", sessions.size());
        m.put("graceHours", graceHours);
        m.put("rollbackHours", rollbackHours);
        m.put("leaseHours", leaseHours);
        return m;
    }
}
