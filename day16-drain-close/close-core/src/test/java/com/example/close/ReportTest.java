package com.example.close;

import com.example.close.bench.CloseBench;
import org.junit.jupiter.api.Test;

/** 复现四张表:`mvn -o -pl close-core test -Dtest=ReportTest`。 */
class ReportTest {

    @Test
    void printAllFourTables() {
        CloseBench.main(new String[0]);
    }
}
