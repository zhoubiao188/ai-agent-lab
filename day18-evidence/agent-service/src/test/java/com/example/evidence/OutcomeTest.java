package com.example.evidence;

import java.util.List;
import org.junit.jupiter.api.Test;

import static com.example.evidence.Observation.*;
import static com.example.evidence.Outcome.*;
import static org.junit.jupiter.api.Assertions.*;

class OutcomeTest {
    @Test
    void lawsForEveryState() {
        for (Outcome a : Outcome.values()) {
            assertEquals(a, a.merge(a));
            assertEquals(a, a.merge(UNKNOWN));
            assertEquals(REVIEW, a.merge(REVIEW));
            for (Outcome b : Outcome.values()) {
                assertEquals(a.merge(b), b.merge(a));
                for (Outcome c : Outcome.values()) {
                    assertEquals(a.merge(b).merge(c), a.merge(b.merge(c)));
                }
            }
        }
    }

    @Test
    void contradictionsCannotBeClearedByAnotherSuccess() {
        assertEquals(REVIEW, PAID.merge(REJECTED).merge(PAID));
        assertEquals(REJECTED, REJECTED.merge(UNKNOWN));
        assertEquals(REVIEW, WRONG_AMOUNT.evidence(29900));
        assertEquals(PAID, WRONG_AMOUNT.evidence(2990));
    }

    @Test
    void compareAllTwentyFourDeliveryOrders() {
        List<Observation> events = List.of(NOT_FOUND, PROCESSING, CALLBACK_PAID, QUERY_PAID);
        int orders = 0;
        int overwritten = 0;
        for (Observation a : events) {
            for (Observation b : events) {
                if (a == b) continue;
                for (Observation c : events) {
                    if (c == a || c == b) continue;
                    Observation last = events.stream()
                            .filter(e -> e != a && e != b && e != c).findFirst().orElseThrow();
                    Outcome result = UNKNOWN;
                    for (Observation event : List.of(a, b, c, last)) {
                        result = result.merge(event.evidence(29900));
                    }
                    assertEquals(PAID, result);
                    orders++;
                    if (last.evidence(29900) != PAID) overwritten++;
                }
            }
        }
        assertEquals(24, orders);
        assertEquals(12, overwritten);
    }
}
