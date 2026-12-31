package com.example.evidence;

// Fixed inputs from a simulated channel. Labels describe observations, not commands.
public enum Observation {
    NOT_FOUND(Outcome.UNKNOWN, null),
    PROCESSING(Outcome.UNKNOWN, 29900L),
    CALLBACK_PAID(Outcome.PAID, 29900L),
    QUERY_PAID(Outcome.PAID, 29900L),
    FINAL_REJECTED(Outcome.REJECTED, 29900L),
    WRONG_AMOUNT(Outcome.PAID, 2990L);

    private final Outcome reported;
    private final Long cents;

    Observation(Outcome reported, Long cents) {
        this.reported = reported;
        this.cents = cents;
    }

    Outcome evidence(long expectedCents) {
        if (cents != null && cents != expectedCents) {
            return Outcome.REVIEW;
        }
        return reported;
    }
}
