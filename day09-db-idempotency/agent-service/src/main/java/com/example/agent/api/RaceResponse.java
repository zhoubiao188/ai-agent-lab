package com.example.agent.api;

import com.example.idem.bench.BenchRow;

import java.util.List;

/** 一次并发实验的完整快照:每个请求看到了什么,数据库最后变成了什么样。 */
public record RaceResponse(
        String mode,
        String scenario,
        int threads,
        List<OutcomeView> outcomes,
        long ledgerRows,
        long notifyRows,
        String finalStatus,
        int corrupted,
        long elapsedMillis) {

    public record OutcomeView(int thread, int code, boolean replayed, String body) {
    }

    public static RaceResponse of(String mode, String scenario, int threads,
                                  List<OutcomeView> outcomes, long ledgerRows, long notifyRows,
                                  String finalStatus, int corrupted, long elapsedMillis) {
        return new RaceResponse(mode, scenario, threads, outcomes, ledgerRows, notifyRows,
                finalStatus, corrupted, elapsedMillis);
    }

    /** 评测表,前端直接渲染。 */
    public record BenchResponse(List<BenchRow> rows) {
    }
}
