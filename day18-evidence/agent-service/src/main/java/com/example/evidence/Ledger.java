package com.example.evidence;

import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class Ledger {
    private final JdbcTemplate jdbc;

    public Ledger(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public UUID open(long cents) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO refund (id, amount_cents, outcome) VALUES (?, ?, 'UNKNOWN')", id, cents);
        return id;
    }

    record Entry(long cents, Outcome outcome) {}

    @Transactional
    public Outcome accept(UUID id, Observation observation) {
        Entry row = jdbc.queryForObject(
                "SELECT amount_cents, outcome FROM refund WHERE id = ? FOR UPDATE",
                (rs, index) -> new Entry(rs.getLong(1), Outcome.valueOf(rs.getString(2))), id);
        Outcome next = row.outcome().merge(observation.evidence(row.cents()));
        if (next != row.outcome()) {
            jdbc.update("UPDATE refund SET outcome = ? WHERE id = ?", next.name(), id);
        }
        return next;
    }

    void closeSimulation(UUID id) {
        jdbc.update("DELETE FROM refund WHERE id = ?", id);
    }
}
