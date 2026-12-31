package com.example.evidence;

public enum Outcome {
    UNKNOWN, PAID, REJECTED, REVIEW;

    public Outcome merge(Outcome incoming) {
        if (incoming == UNKNOWN || incoming == this) {
            return this;
        }
        if (this == UNKNOWN) {
            return incoming;
        }
        return REVIEW;
    }

    public String action() {
        return switch (this) {
            case UNKNOWN -> "QUERY_ORIGINAL";
            case PAID -> "STOP_PAID";
            case REJECTED -> "STOP_REJECTED";
            case REVIEW -> "MANUAL_REVIEW";
        };
    }
}
