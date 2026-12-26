package com.example.reconcile.handoff;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 会话槽位登记表(网关侧):管"谁有资格把一个会话搬到新版本"。
 *
 * <p>Day 14 的表只管版本什么时候被回收;这张表管迁移的那一刻:
 * <ul>
 *   <li>有在途操作的会话不能直接改钉版本 → 409 + {@code X-Handoff-Required},给出交班单号;</li>
 *   <li>干净会话直接改钉版本、epoch + 1;</li>
 *   <li>认领交班单要带 epoch:同一个 epoch 只认第一个 owner,第二个恢复者(重投、
 *       回滚期残留的旧实例)一律 409 {@code fenced} —— 这就是 C4 的栅栏。</li>
 * </ul>
 *
 * <p>epoch 只增不减:老实例拿着小 epoch 来认领,即使 owner 槽是空的也会被挡。
 */
public class HandoffRegistry {

    public record Begin(boolean ok, boolean handoffRequired, int httpStatus, long epoch,
                        String handoffId, String reason) {
        static Begin ok(long epoch) {
            return new Begin(true, false, 200, epoch, null, "migrated");
        }

        static Begin handoff(long offeredEpoch, String handoffId) {
            return new Begin(false, true, 409, offeredEpoch, handoffId, "handoff-required");
        }

        static Begin fail(int status, String reason) {
            return new Begin(false, false, status, -1, null, reason);
        }
    }

    public record Claim(boolean ok, int httpStatus, long epoch, String reason) {
        static Claim ok(long epoch, String reason) {
            return new Claim(true, 200, epoch, reason);
        }

        static Claim fail(int status, String reason) {
            return new Claim(false, status, -1, reason);
        }
    }

    public record View(String sessionId, int pinnedVersion, long epoch, int pendingOps,
                       String owner, String state) {
    }

    private static final class Slot {
        int pinned;
        long epoch;
        int pendingOps;
        String owner;
        int target;
    }

    private final Map<String, Slot> slots = new LinkedHashMap<>();

    /** 新建一个会话槽位:钉在 version 上,带上 pendingOps 个在途操作。 */
    public synchronized void register(String sessionId, int version, int pendingOps) {
        Slot s = new Slot();
        s.pinned = version;
        s.pendingOps = pendingOps;
        slots.put(sessionId, s);
    }

    public synchronized boolean exists(String sessionId) {
        return slots.containsKey(sessionId);
    }

    public synchronized void setPending(String sessionId, int pendingOps) {
        Slot s = must(sessionId);
        s.pendingOps = pendingOps;
    }

    /**
     * 客户端请求把会话从 from 搬到 to。
     *
     * <p>没有在途操作:直接改钉版本、epoch + 1(这是 Day 14 的"惰性迁移")。
     * 有在途操作:拒绝,给出一张待认领的交班单号,epoch 先不动。
     */
    public synchronized Begin beginMigration(String sessionId, int from, int to) {
        Slot s = slots.get(sessionId);
        if (s == null) {
            return Begin.fail(404, "no-such-session");
        }
        if (s.pinned != from) {
            return Begin.fail(409, "version-conflict:pinned-v" + s.pinned);
        }
        if (s.owner != null) {
            return Begin.fail(409, "migration-in-progress:owner=" + s.owner);
        }
        if (s.pendingOps > 0) {
            long offered = s.epoch + 1;
            return Begin.handoff(offered, sessionId + ":e" + offered + ":v" + from + "->v" + to);
        }
        s.pinned = to;
        s.epoch++;
        return Begin.ok(s.epoch);
    }

    /**
     * 某个恢复者拿着交班单来认领恢复权。
     *
     * @param epoch 交班单/移交消息里带的 epoch
     * @param owner 恢复者实例 ID
     */
    public synchronized Claim claim(String sessionId, long epoch, int toVersion, String owner) {
        Slot s = slots.get(sessionId);
        if (s == null) {
            return Claim.fail(404, "no-such-session");
        }
        if (epoch < s.epoch) {
            return Claim.fail(409, "fenced:stale-epoch(" + epoch + "<" + s.epoch + ")");
        }
        if (s.owner != null) {
            if (s.owner.equals(owner)) {
                // 同一个恢复者超时重试:幂等成功,不做第二次
                return Claim.ok(s.epoch, "already-owned-by-you");
            }
            return Claim.fail(409, "fenced:already-claimed-by-" + s.owner);
        }
        if (epoch > s.epoch + 1) {
            return Claim.fail(409, "bad-epoch:" + epoch + ">" + (s.epoch + 1));
        }
        s.epoch = epoch;
        s.owner = owner;
        s.target = toVersion;
        s.pinned = toVersion;
        return Claim.ok(s.epoch, "claimed");
    }

    /** 恢复者把交班单里最后一笔在途操作对完账、回写完,释放恢复权。 */
    public synchronized Claim complete(String sessionId, String owner) {
        Slot s = slots.get(sessionId);
        if (s == null) {
            return Claim.fail(404, "no-such-session");
        }
        if (s.owner == null || !s.owner.equals(owner)) {
            return Claim.fail(409, "fenced:not-owner");
        }
        s.owner = null;
        s.pendingOps = 0;
        return Claim.ok(s.epoch, "completed");
    }

    public synchronized View view(String sessionId) {
        Slot s = must(sessionId);
        return new View(sessionId, s.pinned, s.epoch, s.pendingOps, s.owner,
                s.owner == null ? (s.pendingOps > 0 ? "dirty" : "clean") : "migrating");
    }

    private Slot must(String sessionId) {
        Slot s = slots.get(sessionId);
        if (s == null) {
            throw new IllegalArgumentException("no such session: " + sessionId);
        }
        return s;
    }
}
