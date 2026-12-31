package com.example.evidence;

import java.util.*;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@SpringBootApplication
@RestController
public class AgentService {
    private final Ledger ledger;

    public AgentService(Ledger ledger) {
        this.ledger = ledger;
    }

    public static void main(String[] args) {
        SpringApplication.run(AgentService.class, args);
    }

    public record Step(Observation event, Outcome lastWrite, Outcome merged, String action) {}

    @PostMapping("/api/replay")
    @Transactional
    public List<Step> replay(@RequestBody List<Observation> events) {
        if (events.isEmpty() || events.size() > 32 || events.stream().anyMatch(Objects::isNull)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Expected 1 to 32 observations");
        }
        long cents = 29900;
        UUID id = ledger.open(cents);
        List<Step> steps = new ArrayList<>();
        for (Observation event : events) {
            Outcome merged = ledger.accept(id, event);
            steps.add(new Step(event, event.evidence(cents), merged, merged.action()));
        }
        ledger.closeSimulation(id);
        return steps;
    }
}
