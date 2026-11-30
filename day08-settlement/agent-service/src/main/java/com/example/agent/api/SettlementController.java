package com.example.agent.api;

import com.example.agent.bench.SettlementBench;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class SettlementController {

    private final SessionService session;

    public SettlementController(SessionService session) {
        this.session = session;
    }

    @GetMapping("/configs")
    public List<Map<String, Object>> configs() {
        return SettlementBench.CONFIGS.stream().map(c -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", c.id());
            m.put("label", c.label());
            m.put("writeAheadIntent", c.options().writeAheadIntent());
            m.put("maxAttempts", c.options().maxAttempts());
            m.put("compensate", c.options().compensate());
            m.put("timeoutAsFailure", c.options().timeoutAsFailure());
            m.put("reconcile", c.reconcile());
            return m;
        }).toList();
    }

    @PostMapping("/run")
    public Map<String, Object> run(@RequestBody RunRequest request) {
        return session.run(request);
    }

    @GetMapping("/journal")
    public List<Map<String, Object>> journal(@RequestParam(defaultValue = "200") int limit) {
        return session.journal(limit);
    }

    @GetMapping("/world")
    public Map<String, Object> world() {
        return session.world();
    }

    @PostMapping("/reconcile")
    public Map<String, Object> reconcile() {
        return session.reconcile();
    }

    @PostMapping("/heal")
    public Map<String, Object> heal() {
        return session.heal();
    }

    @PostMapping("/reset")
    public Map<String, Object> reset() {
        session.reset();
        return Map.of("ok", true);
    }

    @PostMapping("/bench")
    public Map<String, Object> bench(@RequestParam(defaultValue = "200") int sagas) {
        List<SettlementBench.Result> results = SettlementBench.runAll(sagas, 20261130L);
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("sagas", sagas);
        view.put("results", results);
        view.put("table", SettlementBench.table(results));
        return view;
    }
}
