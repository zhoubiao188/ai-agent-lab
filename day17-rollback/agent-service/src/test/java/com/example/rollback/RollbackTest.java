package com.example.rollback;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static com.example.rollback.Rollback.*;
import static org.junit.jupiter.api.Assertions.*;

class RollbackTest {
    @ParameterizedTest
    @CsvSource({
            "10, OPEN, 3", "17, OPEN, 3", "18, OPEN, 3", "19, OPEN, 2",
            "20, SEALED, 2", "22, SEALED, 2", "23, SEALED, 1",
            "37, SEALED, 1", "38, SEALED, 0", "45, CLOSED, 0",
            "89, CLOSED, 0", "90, PURGED, 0"
    })
    void counts(int minute, Stage stage, int eligible) {
        Report report = preview(minute);
        assertEquals(stage, report.stage());
        assertEquals(eligible, report.eligible());
        assertEquals(7, report.rows().size());
    }

    @Test
    void crossingSealRequiresReopen() {
        assertEquals(Action.SWITCH, decide(CASES.get(0), 17).action());
        assertEquals(Action.REOPEN_FIRST, decide(CASES.get(0), 18).action());
        assertEquals(25, decide(CASES.get(0), 18).finishAt());
    }

    @Test
    void sideEffectsAndIncompatibleDataTakePriority() {
        for (int minute = 0; minute <= 120; minute++) {
            var rows = preview(minute).rows();
            assertEquals(Action.KEEP_V2, rows.get(3).action());
            assertEquals(Action.RECONCILE, rows.get(4).action());
            assertEquals(Action.RECONCILE, rows.get(5).action());
            assertEquals(Action.KEEP_V2, rows.get(6).action());
        }
    }

    @Test
    void rejectInvalidTime() {
        assertThrows(IllegalArgumentException.class, () -> preview(-1));
        assertThrows(IllegalArgumentException.class, () -> preview(121));
    }

    @Test
    void afterSealOrDispatchCannotSwitchDirectly() {
        var demo = new Handoff();
        assertFalse(demo.switchToV1(demo.snapshot(), 20));
        assertTrue(demo.reserveDispatch(demo.snapshot()));
        assertFalse(demo.switchToV1(demo.snapshot(), 10));
    }

    @Test
    void bothOrdersFenceStaleWriters() {
        var first = Handoff.replay(Handoff.Writer.ROLLBACK);
        assertTrue(first.switched());
        assertFalse(first.dispatched());
        var second = Handoff.replay(Handoff.Writer.DISPATCH);
        assertFalse(second.switched());
        assertTrue(second.dispatched());
    }

    @Test
    void competingWritersHaveExactlyOneWinner() throws Exception {
        var pool = Executors.newFixedThreadPool(2);
        try {
            for (int i = 0; i < 1000; i++) {
                var demo = new Handoff();
                var seen = demo.snapshot();
                var start = new CyclicBarrier(2);
                var rollback = pool.submit(() -> {
                    start.await(5, TimeUnit.SECONDS);
                    return demo.switchToV1(seen, 10);
                });
                var dispatch = pool.submit(() -> {
                    start.await(5, TimeUnit.SECONDS);
                    return demo.reserveDispatch(seen);
                });
                boolean switched = rollback.get(6, TimeUnit.SECONDS);
                assertNotEquals(switched, dispatch.get(6, TimeUnit.SECONDS));
                assertEquals(8, demo.snapshot().epoch());
                assertEquals(switched ? "v1" : "v2", demo.snapshot().version());
                assertEquals(switched ? Effect.NONE : Effect.IN_FLIGHT, demo.snapshot().effect());
            }
        } finally {
            pool.shutdownNow();
        }
    }
}
