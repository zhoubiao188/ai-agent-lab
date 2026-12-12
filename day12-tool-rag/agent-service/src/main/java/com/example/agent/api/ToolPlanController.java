package com.example.agent.api;

import com.example.agent.plan.DemoService;
import com.example.toolrag.bench.ChurnBench;
import com.example.toolrag.bench.KSweep;
import com.example.toolrag.bench.Row;
import com.example.toolrag.bench.ToolBench;
import com.example.toolrag.bench.VagueSweep;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 四张表 + 一个会话回放。表是缓存的(整个进程算一次就够),
 * 回放是每次重算的(它要展示逐轮缓存状态)。
 */
@RestController
@RequestMapping("/api")
public class ToolPlanController {

    private final DemoService demo;

    public ToolPlanController(DemoService demo) {
        this.demo = demo;
    }

    @GetMapping("/summary")
    public Map<String, Object> summary() {
        return Map.of("text", demo.summary(), "modes", List.of(
                "FULL", "RAG_SCORE", "RAG_STABLE", "RAG_STABLE_RETRY",
                "CORE_STABLE", "CORE_STABLE_RETRY", "CORE_STICKY_RETRY"));
    }

    @GetMapping("/tools")
    public List<DemoService.ToolView> tools(@RequestParam(defaultValue = "false") boolean coreOnly,
                                            @RequestParam(required = false) String domain) {
        return demo.catalog(coreOnly, domain);
    }

    @GetMapping("/replay")
    public DemoService.Trace replay(@RequestParam(defaultValue = "RAG_STABLE") String mode,
                                    @RequestParam(defaultValue = "8") int k,
                                    @RequestParam(defaultValue = "2") int session) {
        return demo.replay(mode, k, session);
    }

    @PostMapping("/replay")
    public DemoService.Trace replayPost(@RequestBody ReplayReq req) {
        return demo.replay(req.mode(), req.k(), req.session());
    }

    public record ReplayReq(String mode, int k, int session) {
    }

    @GetMapping("/bench/matrix")
    public List<Row> matrix() {
        return ToolBench.runAll();
    }

    @GetMapping("/bench/k")
    public List<com.example.toolrag.bench.KRow> kSweep() {
        return KSweep.run();
    }

    @GetMapping("/bench/churn")
    public List<com.example.toolrag.bench.ChurnRow> churn() {
        return ChurnBench.run();
    }

    @GetMapping("/bench/vague")
    public List<com.example.toolrag.bench.VagueRow> vague() {
        return VagueSweep.run();
    }
}
