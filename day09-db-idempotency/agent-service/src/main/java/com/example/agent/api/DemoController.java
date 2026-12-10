package com.example.agent.api;

import com.example.idem.bench.BenchRow;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@CrossOrigin
@RestController
@RequestMapping("/api")
public class DemoController {

    private final DemoService demo;

    public DemoController(DemoService demo) {
        this.demo = demo;
    }

    @GetMapping("/modes")
    public List<Map<String, Object>> modes() {
        return demo.modes();
    }

    @PostMapping("/race")
    public RaceResponse race(@RequestBody RaceRequest request) {
        return demo.race(request);
    }

    @GetMapping("/bench")
    public List<BenchRow> bench() {
        return demo.bench();
    }

    @GetMapping("/health")
    public Map<String, Object> health() {
        return Map.of("status", "UP");
    }
}
