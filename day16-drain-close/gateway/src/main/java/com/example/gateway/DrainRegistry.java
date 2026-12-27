package com.example.gateway;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 版本排空通道的关闭状态机(演示用,内存版):
 *
 * <pre>
 *   OPEN ──seal──▶ SEALED ──close(未结清==0)──▶ CLOSED(墓碑) ──purge──▶ PURGED
 * </pre>
 *
 * <p>三条规矩:<br>
 * 1、没封口不能关:SEALED 之前排空队列还接新单,永远排不空;<br>
 * 2、未结清不为 0 不能关:close 返回 409,除非显式 force(强关就等于承认要制造幽灵调用);<br>
 * 3、墓碑删了(PURGED)之后,迟到的回调与旧客户端重试只剩 404。
 */
public class DrainRegistry {

    public enum State {OPEN, SEALED, CLOSED, PURGED}

    public static class Slot {
        public int version;
        public State state = State.OPEN;
        public int unsettled;
        public long sealedAt;
        public long closedAt;
        public long purgedAt;
    }

    private final Map<Integer, Slot> slots = new ConcurrentHashMap<>();

    public record View(int version, String state, int unsettled, boolean tombstone,
                       List<String> history) {
    }

    public record Result(boolean ok, int status, String error, View view) {
        static Result fail(int status, String error, View view) {
            return new Result(false, status, error, view);
        }
    }

    public synchronized View register(int version, int unsettled) {
        Slot s = new Slot();
        s.version = version;
        s.unsettled = unsettled;
        slots.put(version, s);
        return view(version);
    }

    public synchronized View view(int version) {
        Slot s = slots.get(version);
        if (s == null) {
            return null;
        }
        List<String> h = new ArrayList<>();
        h.add("register v" + version + " → OPEN");
        if (s.sealedAt > 0) {
            h.add("seal → SEALED");
        }
        if (s.closedAt > 0) {
            h.add("close → CLOSED(墓碑)");
        }
        if (s.purgedAt > 0) {
            h.add("purge → PURGED(墓碑已删)");
        }
        return new View(s.version, s.state.name(), s.unsettled, s.state == State.CLOSED, h);
    }

    public State stateOf(int version) {
        Slot s = slots.get(version);
        return s == null ? null : s.state;
    }

    public synchronized Result seal(int version) {
        Slot s = slots.get(version);
        if (s == null) {
            return Result.fail(404, "version-unknown", null);
        }
        if (s.state != State.OPEN) {
            return Result.fail(409, "cannot-seal-from-" + s.state, view(version));
        }
        s.state = State.SEALED;
        s.sealedAt = System.currentTimeMillis();
        return new Result(true, 200, null, view(version));
    }

    public synchronized Result setUnsettled(int version, int n) {
        Slot s = slots.get(version);
        if (s == null) {
            return Result.fail(404, "version-unknown", null);
        }
        if (s.state == State.CLOSED || s.state == State.PURGED) {
            return Result.fail(409, "already-" + s.state + ":未结清数只能由对账回写,不能手改", view(version));
        }
        s.unsettled = Math.max(0, n);
        return new Result(true, 200, null, view(version));
    }

    public synchronized Result close(int version, boolean force) {
        Slot s = slots.get(version);
        if (s == null) {
            return Result.fail(404, "version-unknown", null);
        }
        if (s.state != State.SEALED) {
            return Result.fail(409, s.state == State.OPEN ? "not-sealed:先封口再排空" : "already-" + s.state, view(version));
        }
        if (s.unsettled > 0 && !force) {
            return Result.fail(409, "not-drained:未结清 " + s.unsettled + " 笔,关掉就是把它们变成幽灵调用", view(version));
        }
        s.state = State.CLOSED;
        s.closedAt = System.currentTimeMillis();
        return new Result(true, 200, null, view(version));
    }

    public synchronized Result purge(int version) {
        Slot s = slots.get(version);
        if (s == null) {
            return Result.fail(404, "version-unknown", null);
        }
        if (s.state != State.CLOSED) {
            return Result.fail(409, "not-closed:只有关了排空通道才能删墓碑", view(version));
        }
        s.state = State.PURGED;
        s.purgedAt = System.currentTimeMillis();
        return new Result(true, 200, null, view(version));
    }
}
