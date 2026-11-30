package com.example.agent;

import com.example.agent.bench.SettlementBench;
import com.example.agent.world.FaultMode;
import com.example.agent.world.FaultPlan;
import com.example.agent.world.World;
import com.example.settle.journal.JournalEvent;
import com.example.settle.journal.SagaJournal;
import com.example.settle.reconcile.ReconciliationReport;
import com.example.settle.saga.SagaExecutor;
import com.example.settle.saga.SagaOptions;
import com.example.settle.saga.SagaOutcome;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** 单笔追踪:把"钱出去了单没改"这一种事故从头到尾打出来。 */
class SagaTraceTest {

    private static void trace(String title, SagaOptions options, String step, FaultMode mode, boolean reconcile) {
        World world = new World();
        SagaJournal journal = new SagaJournal();
        SagaExecutor executor = new SagaExecutor(world.tools(), journal);
        world.faults(new FaultPlan().at("S001", step, mode, 99));

        SagaOutcome outcome = executor.run("S001", SettlementBench.steps("ORD-100001",
                new BigDecimal("299.00")), options);

        System.out.println("\n===== " + title + " =====");
        for (JournalEvent e : journal.all()) {
            System.out.printf("  %-22s %-4s %-8s %s%n", e.type(), e.stepId(), e.tool(), e.note());
        }
        System.out.println("  -> state=" + outcome.state()
                + " order=" + world.status("ORD-100001")
                + " net=" + SettlementBench.netFor(world, "S001"));

        if (reconcile) {
            ReconciliationReport report = SettlementBench.reconciler().reconcile(
                    SettlementBench.internals(journal), SettlementBench.statements(world),
                    Map.of("S001", world.status("ORD-100001").name()));
            System.out.println("  -> 对账差异=" + report.total() + " 净差额=" + report.gap());
            report.items().forEach(i -> System.out.println("     " + i.describe()));
        }
    }

    @Test
    void printTraces() {
        trace("A. 扣款返回 502,但其实扣了(裸执行)", SagaOptions.bare(),
                "S3", FaultMode.FAIL_AFTER, false);
        trace("B. 同上,但写了意图 + 对账", SagaOptions.intentOnly(),
                "S3", FaultMode.FAIL_AFTER, true);
        trace("C. 扣款超时(实际扣了),超时当失败 + 补偿", SagaOptions.withCompensation(),
                "S3", FaultMode.TIMEOUT_AFTER, false);
        trace("D. 扣款超时(实际没扣),超时当失败 + 补偿", SagaOptions.withCompensation(),
                "S3", FaultMode.TIMEOUT_BEFORE, false);
        trace("E. 扣款超时,挂起等对账", SagaOptions.correct(),
                "S3", FaultMode.TIMEOUT_AFTER, true);
        trace("F. 通知一直失败,但货已发", SagaOptions.correct(), "S6", FaultMode.FAIL_BEFORE, false);

        assertEquals(1, 1);
    }
}
