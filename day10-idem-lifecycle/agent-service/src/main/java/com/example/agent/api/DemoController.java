package com.example.agent.api;

import com.example.life.bench.BenchRow;
import com.example.life.bench.KeyRow;
import com.example.life.bench.KeyStrategyBench;
import com.example.life.bench.LifecycleBench;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/** 前端要的三样东西:一次扣款、一次时间旅行、两张评测表。 */
@RestController
@RequestMapping("/api")
@CrossOrigin
public class DemoController {

    private final DemoService demo;

    public DemoController(DemoService demo) {
        this.demo = demo;
    }

    @PostMapping("/orders")
    public Map<String, Object> createOrder(@RequestBody ChargeRequest req) {
        demo.createOrder(req.orderId(), req.sku(), req.amount());
        return demo.ledger(req.orderId());
    }

    @PostMapping("/charge")
    public Map<String, Object> charge(@RequestBody ChargeRequest req) {
        var outcome = demo.charge(req.idemKey(), req.orderId(), req.sku(), req.amount());
        return Map.of(
                "code", outcome.code(),
                "body", outcome.body(),
                "applied", outcome.applied(),
                "note", outcome.note(),
                "ledger", demo.ledger(req.orderId()));
    }

    @PostMapping("/advance")
    public Map<String, Object> advance(@RequestParam long hours) {
        return demo.advance(hours * 3_600_000L);
    }

    @GetMapping("/state")
    public Map<String, Object> state() {
        return demo.state();
    }

    @GetMapping("/ledger")
    public Map<String, Object> ledger(@RequestParam String orderId) {
        return demo.ledger(orderId);
    }

    @GetMapping("/bench/lifecycle")
    public List<BenchRow> lifecycleBench() {
        return LifecycleBench.runAll();
    }

    @GetMapping("/bench/keys")
    public List<KeyRow> keyBench() {
        return KeyStrategyBench.runAll();
    }

    public record ChargeRequest(String idemKey, String orderId, String sku, String amount) {
    }
}
