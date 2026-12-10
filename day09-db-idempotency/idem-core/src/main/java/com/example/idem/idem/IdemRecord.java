package com.example.idem.idem;

/** 一条幂等记录的快照。 */
public record IdemRecord(
        String key,
        String requestHash,
        IdemState state,
        int responseCode,
        String responseBody,
        long updatedAtMillis) {
}
