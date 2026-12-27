package com.example.agent.api;

import com.example.agent.service.CloseService;
import com.example.close.sim.CloseSim;
import com.example.close.sim.QuietSim;
import com.example.close.sim.SealSim;
import com.example.close.sim.TombstoneSim;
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
 * 表 1~4 与交互回放都直接调用 close-core 现场跑出来。
 */
@RestController
@RequestMapping("/api")
@CrossOrigin
public class CloseController {

    private final CloseService svc;

    public CloseController(CloseService svc) {
        this.svc = svc;
    }

    @GetMapping("/health")
    public Map<String, Object> health() {
        return Map.of("ok", true, "service", "drain-close-agent", "day", 16);
    }

    @GetMapping("/assumptions")
    public Map<String, Object> assumptions() {
        return svc.assumptions();
    }

    @GetMapping("/close")
    public List<CloseSim.MatrixRow> close() {
        return svc.close();
    }

    @GetMapping("/seal")
    public List<SealSim.Row> seal() {
        return svc.seal();
    }

    @GetMapping("/quiet")
    public List<QuietSim.Row> quiet() {
        return svc.quiet();
    }

    @GetMapping("/tombstone")
    public List<TombstoneSim.Row> tombstone() {
        return svc.tombstone();
    }

    @GetMapping("/shapes")
    public List<Map<String, Object>> shapes() {
        return svc.shapes();
    }

    @GetMapping("/rules")
    public List<Map<String, Object>> rules() {
        return svc.rules();
    }

    @GetMapping("/text/{table}")
    public ResponseEntity<String> text(@PathVariable String table) {
        return ResponseEntity.ok()
                .header("Content-Type", "text/plain;charset=UTF-8")
                .body(svc.text(table));
    }

    public record ReplayReq(String shape, String rule, Integer attempt) {
    }

    /** 交互回放:选一种在途形态 + 一档判空口径,看这一次关闭是安全、误关还是挂死。 */
    @PostMapping("/replay")
    public CloseSim.ReplayResult replay(@RequestBody ReplayReq req) {
        return svc.replay(req.shape(), req.rule(), req.attempt());
    }
}
