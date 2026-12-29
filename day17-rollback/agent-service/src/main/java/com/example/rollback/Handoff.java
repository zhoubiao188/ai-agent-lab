package com.example.rollback;

import java.util.concurrent.atomic.AtomicReference;
import static com.example.rollback.Rollback.*;

// One isolated rehearsal. Both writers use the same immutable snapshot and CAS target.
final class Handoff {
    enum Writer { ROLLBACK, DISPATCH }
    record State(int epoch, String version, Effect effect) {}
    record Outcome(Writer first, boolean switched, boolean dispatched, State state) {}

    private final AtomicReference<State> current =
            new AtomicReference<>(new State(7, "v2", Effect.NONE));

    State snapshot() {
        return current.get();
    }

    boolean switchToV1(State seen, int minute) {
        if (!seen.version().equals("v2") || seen.effect() != Effect.NONE) return false;
        if (decide(CASES.get(0), minute).action() != Action.SWITCH) return false;
        return current.compareAndSet(seen, new State(seen.epoch() + 1, "v1", Effect.NONE));
    }

    boolean reserveDispatch(State seen) {
        if (!seen.version().equals("v2") || seen.effect() != Effect.NONE) return false;
        return current.compareAndSet(seen, new State(seen.epoch() + 1, "v2", Effect.IN_FLIGHT));
    }

    // Enumerate both orderings deterministically. No actual payment is sent.
    static Outcome replay(Writer first) {
        Handoff demo = new Handoff();
        State initial = demo.snapshot();
        boolean switched;
        boolean dispatched;
        if (first == Writer.DISPATCH) {
            dispatched = demo.reserveDispatch(initial);
            switched = demo.switchToV1(initial, 10);
        } else {
            switched = demo.switchToV1(initial, 10);
            dispatched = demo.reserveDispatch(initial);
        }
        return new Outcome(first, switched, dispatched, demo.snapshot());
    }
}
