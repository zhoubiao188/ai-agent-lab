package com.example.idem.bench;

/**
 * 一行评测结果。
 *
 * <p>只留四个数字,因为只有这四个能直接翻译成事故:
 * 账本行数(钱对不对)、通知条数(用户被打扰几次)、错乱单数(数据对不对)、成功/拒绝(用户看到什么)。
 * 其它指标都能从这四个推出来,多写只会让表变长而不变清楚。
 */
public record BenchRow(
        String mode,
        String scenario,
        int orders,
        int attempts,
        int accepted,
        int rejected,
        int errors,
        int corrupted,
        double ledgerPerOrder,
        double notifyPerOrder,
        long elapsedMillis) {
}
