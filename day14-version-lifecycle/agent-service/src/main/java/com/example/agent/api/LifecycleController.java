package com.example.agent.api;

import com.example.agent.service.LifecycleService;
import com.example.lifecycle.bench.LifecycleBench;
import com.example.lifecycle.bench.LifecycleRow;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 所有接口都在 /api 下,网关把 /api/** 转到这里。
 * 页面上的每一行都是现场从 lifecycle-core 跑出来的,没有假数据。
 */
@RestController
@RequestMapping("/api")
@CrossOrigin
public class LifecycleController {

    private final LifecycleService svc;

    public LifecycleController(LifecycleService svc) {
        this.svc = svc;
    }

    @GetMapping("/health")
    public Map<String, Object> health() {
        return Map.of("ok", true, "service", "lifecycle-agent", "versions", 90);
    }

    @GetMapping("/assumptions")
    public Map<String, Object> assumptions() {
        return svc.assumptions();
    }

    /** 表 1:寿命阶梯 + 表 4 敏感性。 */
    @GetMapping("/ladder")
    public List<LifecycleRow> ladder() {
        return svc.ladder();
    }

    /** 表 2:迁移方式。 */
    @GetMapping("/migration")
    public List<LifecycleRow> migration() {
        return svc.migration();
    }

    /** 表 3:租约扫描。 */
    @GetMapping("/lease")
    public List<LifecycleBench.LeaseRow> lease() {
        return svc.lease();
    }

    /** 表 4:持有成本假设 × 最优点。 */
    @GetMapping("/sensitivity")
    public List<LifecycleBench.SensitivityRow> sensitivity() {
        return svc.sensitivity();
    }

    /** 版本台账:策略 P0 / P3 / P4 / P5。 */
    @GetMapping("/timeline")
    public LifecycleService.Timeline timeline(@RequestParam(defaultValue = "P3") String policy) {
        return svc.timeline(policy);
    }

    @GetMapping("/ladder/text")
    public ResponseEntity<String> ladderText() {
        return text(LifecycleBench.formatLadder(svc.ladder()));
    }

    @GetMapping("/migration/text")
    public ResponseEntity<String> migrationText() {
        return text(LifecycleBench.formatMigration(svc.migration()));
    }

    @GetMapping("/lease/text")
    public ResponseEntity<String> leaseText() {
        return text(LifecycleBench.formatLease(svc.lease()));
    }

    @GetMapping("/sensitivity/text")
    public ResponseEntity<String> sensitivityText() {
        return text(LifecycleBench.formatSensitivity(svc.sensitivity()));
    }

    private static ResponseEntity<String> text(String body) {
        return ResponseEntity.ok().header("Content-Type", "text/plain;charset=UTF-8").body(body);
    }

    public record SimReq(int idleTtlHours, int maxLifetimeHours, String migration, boolean lazy,
                         boolean gc, int graceHours, int rollbackHours, int leaseHours) {
    }

    /** 前端"自己调一个策略":同样的实验,参数随便给。 */
    @PostMapping("/simulate")
    public LifecycleRow simulate(@RequestBody SimReq req) {
        return svc.simulate(req.idleTtlHours(), req.maxLifetimeHours(), req.migration(), req.lazy(),
                req.gc(), req.graceHours(), req.rollbackHours(), req.leaseHours());
    }
}
