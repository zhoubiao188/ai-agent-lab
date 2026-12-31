package com.example.evidence;

import java.util.UUID;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import static com.example.evidence.Observation.*;
import static com.example.evidence.Outcome.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class ReplayTest {
    @Autowired MockMvc mvc;
    @Autowired Ledger ledger;
    @Autowired JdbcTemplate jdbc;

    @Test
    void apiShowsTheRegressionAndCleansUp() throws Exception {
        mvc.perform(post("/api/replay").contentType("application/json").content("""
                ["CALLBACK_PAID","NOT_FOUND","FINAL_REJECTED","QUERY_PAID"]
                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[1].lastWrite").value("UNKNOWN"))
                .andExpect(jsonPath("$[1].merged").value("PAID"))
                .andExpect(jsonPath("$[2].merged").value("REVIEW"))
                .andExpect(jsonPath("$[3].action").value("MANUAL_REVIEW"));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM refund", Integer.class));
    }

    @ParameterizedTest
    @ValueSource(strings = {"[]", "[null]", "[0]", "[\"RETRY\"]", "null"})
    void invalidInput(String body) throws Exception {
        mvc.perform(post("/api/replay").contentType("application/json").content(body))
                .andExpect(status().isBadRequest());
    }

    @Test
    void exactLengthLimit() throws Exception {
        String prefix = "[\"PROCESSING\"".concat(",\"PROCESSING\"".repeat(31));
        mvc.perform(post("/api/replay").contentType("application/json").content(prefix + "]"))
                .andExpect(status().isOk());
        mvc.perform(post("/api/replay").contentType("application/json").content(prefix + ",\"NOT_FOUND\"]"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void competingTransactionsPreserveBothFacts() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            for (int round = 0; round < 100; round++) {
                UUID id = ledger.open(29900);
                CyclicBarrier start = new CyclicBarrier(2);
                Future<Outcome> paid = submit(pool, start, id, CALLBACK_PAID);
                Future<Outcome> rejected = submit(pool, start, id, FINAL_REJECTED);
                paid.get(5, TimeUnit.SECONDS);
                rejected.get(5, TimeUnit.SECONDS);
                assertEquals(REVIEW, ledger.accept(id, NOT_FOUND));
                ledger.closeSimulation(id);
            }
        } finally {
            pool.shutdownNow();
        }
    }

    private Future<Outcome> submit(ExecutorService pool, CyclicBarrier start, UUID id, Observation event) {
        return pool.submit(() -> {
            start.await(3, TimeUnit.SECONDS);
            return ledger.accept(id, event);
        });
    }
}
