package com.example.agent.api;

import com.example.agent.service.BenchService;
import com.example.toolver.bench.GrayBench;
import com.example.toolver.bench.RetentionBench;
import com.example.toolver.bench.RolloutBench;
import com.example.toolver.bench.RolloutRow;
import com.example.toolver.bench.Strategy;
import com.example.toolver.bench.WindowBench;
import com.example.toolver.catalog.Layout;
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
 * 全部接口都在 /api 下,网关直接把 /api/** 转过来。
 *
 * <p>这里刻意不放任何"演示用"的假数据:页面上的每一行都是现场从核心库里跑出来的。
 * 唯一的缓存是"同一组参数只算一次",所以刷新页面不会再等八秒,但也不会看到
 * 上一次运行留下的、和代码对不上的数字。
 */
@RestController
@RequestMapping("/api")
@CrossOrigin
public class VersionController {

    private final BenchService bench;

    public VersionController(BenchService bench) {
        this.bench = bench;
    }

    @GetMapping("/health")
    public Map<String, Object> health() {
        return Map.of("ok", true, "service", "toolver-agent", "versions",
                com.example.toolver.catalog.VersionScript.standard().versions());
    }

    /** 表1:七种发布策略。 */
    @GetMapping("/rollout")
    public List<RolloutRow> rollout() {
        return bench.rollout();
    }

    @GetMapping("/rollout/text")
    public ResponseEntity<String> rolloutText() {
        return ResponseEntity.ok()
                .header("Content-Type", "text/plain;charset=UTF-8")
                .body(RolloutBench.format(bench.rollout()));
    }

    /** 表2:一次变更之后,工具块还剩多少。 */
    @GetMapping("/retention")
    public List<RetentionBench.Row> retention() {
        return bench.retention();
    }

    /** 表3:发布窗口 × 是否钉版本。 */
    @GetMapping("/window")
    public List<WindowBench.Row> window() {
        return bench.window();
    }

    /** 表4:灰度比例 × 是否钉版本。 */
    @GetMapping("/gray")
    public List<GrayBench.Row> gray() {
        return bench.gray();
    }

    @GetMapping("/strategies")
    public List<Strategy> strategies() {
        return bench.ladder();
    }

    @GetMapping("/versions")
    public List<BenchService.VersionView> versions(
            @RequestParam(defaultValue = "FROZEN_DEPRECATED_TAIL") Layout layout,
            @RequestParam(defaultValue = "true") boolean tombstone) {
        return bench.versions(layout, tombstone);
    }

    @GetMapping("/block")
    public BenchService.BlockView block(
            @RequestParam(defaultValue = "0") int version,
            @RequestParam(defaultValue = "FROZEN_DEPRECATED_TAIL") Layout layout,
            @RequestParam(defaultValue = "true") boolean tombstone,
            @RequestParam(defaultValue = "42") long seed,
            @RequestParam(defaultValue = "20") int k) {
        return bench.block(version, layout, tombstone, seed, k);
    }

    public record SimReq(String layout, boolean pin, int batchDays, boolean tombstone,
                         int grayPct, int grayDays) {
    }

    /** 前端"自己调一个策略"用:同样的实验,参数随便给。 */
    @PostMapping("/simulate")
    public RolloutRow simulate(@RequestBody SimReq req) {
        return bench.simulate(req.layout(), req.pin(), req.batchDays(), req.tombstone(),
                req.grayPct(), req.grayDays());
    }
}
