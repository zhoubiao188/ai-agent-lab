package com.example.agent.api;

import com.example.ctx.bench.ContextBench;
import com.example.ctx.bench.ContextRow;
import com.example.ctx.bench.CostCurve;
import com.example.ctx.bench.CurveRow;
import com.example.ctx.bench.RouterBench;
import com.example.ctx.bench.RouterRow;
import com.example.ctx.ctx.Policy;
import com.example.ctx.model.Tier;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 前端要的四样东西:当前会话、一次装配、三张评测表。
 */
@RestController
@RequestMapping("/api")
@CrossOrigin
public class CtxController {

    private final DemoService demo;

    public CtxController(DemoService demo) {
        this.demo = demo;
    }

    @GetMapping("/session")
    public Map<String, Object> session() {
        return demo.session();
    }

    @PostMapping("/assemble")
    public Map<String, Object> assemble(@RequestBody AssembleRequest req) {
        Tier tier = req.tier() == null ? Tier.LARGE : Tier.valueOf(req.tier().toUpperCase());
        Policy policy = req.policy() == null
                ? Policy.STABLE_PREFIX : Policy.valueOf(req.policy().toUpperCase());
        int budget = req.budget() == null ? 2_800 : Math.max(200, req.budget());
        return demo.assemble(budget, policy, Boolean.TRUE.equals(req.useCache()),
                Boolean.TRUE.equals(req.prefixNonce()), tier, Boolean.TRUE.equals(req.autoRoute()));
    }

    @PostMapping("/cache/reset")
    public Map<String, Object> reset() {
        demo.resetCache();
        return Map.of("ok", true);
    }

    @GetMapping("/bench/context")
    public List<ContextRow> contextBench() {
        return ContextBench.runAll();
    }

    @GetMapping("/bench/router")
    public List<RouterRow> routerBench() {
        return RouterBench.runAll();
    }

    @GetMapping("/curve")
    public List<CurveRow> curve() {
        return CostCurve.run();
    }

    public record AssembleRequest(Integer budget, String policy, Boolean useCache,
                                  Boolean prefixNonce, String tier, Boolean autoRoute) {
    }
}
