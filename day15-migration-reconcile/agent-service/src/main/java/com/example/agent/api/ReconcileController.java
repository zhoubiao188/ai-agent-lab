package com.example.agent.api;

import com.example.agent.service.ReconcileService;
import com.example.reconcile.bench.DrainRow;
import com.example.reconcile.bench.DriftRow;
import com.example.reconcile.bench.MatrixRow;
import com.example.reconcile.bench.QueryRow;
import com.example.reconcile.engine.ReconcileEngine;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 所有接口都在 /api 下,网关把 /api/** 转到这里。
 * 表 1~4 与交互回放都直接调用 reconcile-core 现场跑出来。
 */
@RestController
@RequestMapping("/api")
@CrossOrigin
public class ReconcileController {

    private final ReconcileService svc;

    public ReconcileController(ReconcileService svc) {
        this.svc = svc;
    }

    @GetMapping("/health")
    public Map<String, Object> health() {
        return Map.of("ok", true, "service", "reconcile-agent", "day", 15);
    }

    @GetMapping("/assumptions")
    public Map<String, Object> assumptions() {
        return svc.assumptions();
    }

    @GetMapping("/matrix")
    public List<MatrixRow> matrix() {
        return svc.matrix();
    }

    @GetMapping("/query-timeout")
    public List<QueryRow> queryTimeout() {
        return svc.queryTimeout();
    }

    @GetMapping("/drain")
    public List<DrainRow> drain() {
        return svc.drain();
    }

    @GetMapping("/drift")
    public List<DriftRow> drift() {
        return svc.drift();
    }

    @GetMapping("/scenarios")
    public List<Map<String, Object>> scenarios() {
        return svc.scenarios();
    }

    @GetMapping("/strategies")
    public List<Map<String, Object>> strategies() {
        return svc.strategies();
    }

    @GetMapping("/policies")
    public List<Map<String, Object>> policies() {
        return svc.policies();
    }

    @GetMapping("/text/{table}")
    public ResponseEntity<String> text(@PathVariable String table) {
        return ResponseEntity.ok()
                .header("Content-Type", "text/plain;charset=UTF-8")
                .body(svc.text(table));
    }

    public record ReplayReq(String scenario, String strategy, Double timeoutRate, String policy) {
    }

    /** 交互回放:选一个场景 + 一档配置,看交班单、对账查询与每一笔扣款的完整轨迹。 */
    @PostMapping("/replay")
    public ReconcileEngine.EventResult replay(@RequestBody ReplayReq req) {
        double q = req.timeoutRate() == null ? 0.0 : req.timeoutRate();
        return svc.replay(req.scenario(), req.strategy(), q, req.policy());
    }
}
