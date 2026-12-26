package com.example.reconcile.bench;

import com.example.reconcile.domain.Outcome;

import java.util.List;

/** 表 1 的一行:一档配置在七类在途场景下的结局与汇总。 */
public record MatrixRow(
        String code,
        String label,
        List<Outcome> cells,
        int ok,
        int dup,
        int wrong,
        int loss,
        int stuck,
        int manual,
        int total) {

    public double okPct() {
        return total == 0 ? 0.0 : Math.round(ok * 1000.0 / total) / 10.0;
    }

    public int bad() {
        return total - ok;
    }
}
