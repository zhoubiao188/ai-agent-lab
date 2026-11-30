package com.example.agent;

import com.example.agent.bench.SettlementBench;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SettlementBenchTest {

    @Test
    void sameSeedGivesSameNumbers() {
        List<SettlementBench.Result> first = SettlementBench.runAll(200, 20261130L);
        List<SettlementBench.Result> second = SettlementBench.runAll(200, 20261130L);

        for (int i = 0; i < first.size(); i++) {
            assertEquals(first.get(i).netGap(), second.get(i).netGap(), "净差额必须可复现");
            assertEquals(first.get(i).moneyWrong(), second.get(i).moneyWrong());
            assertEquals(first.get(i).stuck(), second.get(i).stuck());
            assertEquals(first.get(i).calls(), second.get(i).calls());
        }
    }

    @Test
    void correctConfigHasNoMoneyError() {
        SettlementBench.Result c4 = SettlementBench.run(SettlementBench.CONFIGS.get(4), 200, 20261130L);
        assertEquals("0.00", c4.netGap(), "超时挂起 + 补偿 + 对账,账面必须平");
        assertTrue(c4.moneyWrong() <= 5,
                "补偿本身也会失败,残差必须是个位数,实际 " + c4.moneyWrong());
    }

    @Test
    void reconcileAloneCreatesPaidButUndelivered() {
        List<SettlementBench.Result> results = SettlementBench.runAll(200, 20261130L);
        SettlementBench.Result c2 = results.get(2);

        assertEquals("0.00", c2.netGap(), "只加对账,账面就能平");
        assertEquals(0, c2.moneyWrong(), "账面上再也找不到矛盾");
        assertTrue(c2.stuck() > 15, "但一堆单停在'钱收了货没发',实际 " + c2.stuck());
    }

    @Test
    void bareConfigIsWorseThanCorrectOne() {
        List<SettlementBench.Result> results = SettlementBench.runAll(200, 20261130L);
        SettlementBench.Result c0 = results.get(0);
        SettlementBench.Result c4 = results.get(4);

        assertTrue(c0.stuck() + c0.moneyWrong() > c4.stuck() + c4.moneyWrong(),
                "裸执行的坏结果应当更多:" + (c0.stuck() + c0.moneyWrong()) + " vs "
                        + (c4.stuck() + c4.moneyWrong()));
        assertTrue(new java.math.BigDecimal(c0.netGap())
                        .compareTo(new java.math.BigDecimal(c4.netGap())) > 0,
                "裸执行少记的钱必须比完整方案多");
    }

    @Test
    void printTable() {
        System.out.println(SettlementBench.table(SettlementBench.runAll(200, 20261130L)));
        for (SettlementBench.Result r : SettlementBench.runAll(200, 20261130L)) {
            System.out.println(r.configId() + " diffs=" + r.diffs()
                    + " fundDiff=" + r.fundDiff() + " completed=" + r.completed());
        }
    }
}
