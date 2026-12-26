package com.example.reconcile.bench;

import com.example.reconcile.domain.Outcome;

/** 表 4 的一行:一类契约漂移,在三种处理方式下的结局。 */
public record DriftRow(String drift, String change, boolean detectable,
                       Outcome none, Outcome adapter, Outcome drain, int n) {
}
