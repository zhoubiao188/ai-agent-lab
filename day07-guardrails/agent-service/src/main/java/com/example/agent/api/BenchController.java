package com.example.agent.api;

import com.example.agent.bench.GuardBench;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/bench")
public class BenchController {

    private final GuardBench bench;

    public BenchController(GuardBench bench) {
        this.bench = bench;
    }

    @GetMapping
    public Map<String, Object> get() {
        return bench.run();
    }

    @PostMapping
    public Map<String, Object> post() {
        return bench.run();
    }
}
