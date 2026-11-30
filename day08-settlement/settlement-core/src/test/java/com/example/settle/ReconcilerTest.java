package com.example.settle;

import com.example.settle.reconcile.DiffItem;
import com.example.settle.reconcile.DiffType;
import com.example.settle.reconcile.Healer;
import com.example.settle.reconcile.HealingTarget;
import com.example.settle.reconcile.InternalRecord;
import com.example.settle.reconcile.ReconciliationReport;
import com.example.settle.reconcile.Reconciler;
import com.example.settle.reconcile.StatementLine;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReconcilerTest {

    private final Reconciler reconciler = new Reconciler(Set.of("PAID", "SHIPPED"));

    private static StatementLine debit(String key, String amount) {
        return new StatementLine("ST-1", key, "S001", StatementLine.Direction.DEBIT,
                new BigDecimal(amount), StatementLine.StatementStatus.SUCCESS, 0L);
    }

    private static InternalRecord internal(String key, String amount, InternalRecord.Status status) {
        return new InternalRecord(key, "S001", "S3", "charge", new BigDecimal(amount), status);
    }

    @Test
    void detectsGhostEntry() {
        ReconciliationReport report = reconciler.reconcile(
                List.of(internal("K1", "-299.00", InternalRecord.Status.UNCERTAIN)),
                List.of(debit("K1", "299.00")),
                Map.of("S001", "PAID"));

        assertEquals(1, report.count(DiffType.GHOST_ENTRY));
        assertEquals(0, report.gap().abs().compareTo(new BigDecimal("299.00")),
                "内部没记成功,外部有 299,差额就是 299");
    }

    @Test
    void detectsLostEntry() {
        ReconciliationReport report = reconciler.reconcile(
                List.of(internal("K1", "-299.00", InternalRecord.Status.SUCCEEDED)),
                List.of(),
                Map.of("S001", "PAID"));

        assertEquals(1, report.count(DiffType.LOST_ENTRY));
        assertEquals(0, report.gap().abs().compareTo(new BigDecimal("299.00")),
                "内部记了 299,外部查无此笔,差额同样是 299");
    }

    @Test
    void detectsDuplicateOnSameKey() {
        ReconciliationReport report = reconciler.reconcile(
                List.of(internal("K1", "-299.00", InternalRecord.Status.SUCCEEDED)),
                List.of(debit("K1", "299.00"), debit("K1", "299.00")),
                Map.of("S001", "PAID"));

        assertEquals(1, report.count(DiffType.DUPLICATE_ENTRY));
    }

    @Test
    void detectsAmountMismatch() {
        ReconciliationReport report = reconciler.reconcile(
                List.of(internal("K1", "-299.00", InternalRecord.Status.SUCCEEDED)),
                List.of(debit("K1", "2990.00")),
                Map.of("S001", "PAID"));

        assertEquals(1, report.count(DiffType.AMOUNT_MISMATCH));
    }

    @Test
    void detectsStateDrift() {
        ReconciliationReport report = reconciler.reconcile(
                List.of(internal("K1", "-299.00", InternalRecord.Status.SUCCEEDED)),
                List.of(debit("K1", "299.00")),
                Map.of("S001", "PENDING"));

        assertEquals(1, report.count(DiffType.STATE_DRIFT), "钱扣了单没改,就是标题里那个状态");
    }

    @Test
    void detectsOrphanIntent() {
        ReconciliationReport report = reconciler.reconcile(
                List.of(internal("K1", "-299.00", InternalRecord.Status.ABSENT)),
                List.of(),
                Map.of("S001", "CANCELLED"));

        assertEquals(1, report.count(DiffType.ORPHAN_INTENT));
        assertEquals(0, report.gap().signum(), "什么都没发生,账面不该有差");
    }

    @Test
    void totalMatchesButDetailDoesNot() {
        // 两笔 150 变成一笔 300,总额一模一样
        ReconciliationReport report = reconciler.reconcile(
                List.of(internal("K1", "-150.00", InternalRecord.Status.SUCCEEDED),
                        internal("K2", "-150.00", InternalRecord.Status.SUCCEEDED)),
                List.of(debit("K1", "300.00")),
                Map.of("S001", "PAID"));

        assertEquals(0, report.gap().signum(), "总额相等");
        assertTrue(report.total() > 0, "逐笔对不上,总额相等没有意义");
    }

    @Test
    void healsOnlySafeKinds() {
        ReconciliationReport report = reconciler.reconcile(
                List.of(internal("K1", "-299.00", InternalRecord.Status.SUCCEEDED),
                        internal("K2", "-150.00", InternalRecord.Status.SUCCEEDED)),
                List.of(debit("K1", "299.00"), debit("K1", "299.00"), debit("K2", "150.00")),
                Map.of("S001", "PENDING"));

        List<String> touched = new ArrayList<>();
        Healer.Result result = new Healer(new HealingTarget() {
            @Override
            public void backfillEntry(DiffItem item) {
                touched.add("backfill:" + item.type());
            }

            @Override
            public void applyBusinessStatus(DiffItem item) {
                touched.add("status:" + item.type());
            }

            @Override
            public void closeIntent(DiffItem item) {
                touched.add("close:" + item.type());
            }
        }).apply(report);

        assertTrue(touched.stream().anyMatch(t -> t.contains("STATE_DRIFT")));
        assertTrue(result.manual().stream().anyMatch(i -> i.type() == DiffType.DUPLICATE_ENTRY),
                "重复扣款不能自动退");
    }
}
