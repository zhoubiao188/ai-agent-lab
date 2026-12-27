package com.example.agent.service;

import com.example.close.domain.Rule;
import com.example.close.domain.Shape;
import com.example.close.sim.CloseSim;
import com.example.close.sim.QuietSim;
import com.example.close.sim.SealSim;
import com.example.close.sim.TombstoneSim;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 四张表与交互回放。每次请求现算(纯内存确定性模拟),没有缓存也没有假数据。 */
@Service
public class CloseService {

    public Map<String, Object> assumptions() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("episodes", CloseSim.EPISODES);
        m.put("seed", CloseSim.SEED);
        m.put("horizon", "30 天");
        m.put("reaper", "t=60s 重放器发现租约过期");
        m.put("replayAt", "t=122s 对无终态凭据的调用做同键重放");
        m.put("recon", "t=1h+60s、t=7h+60s 两次对账查询");
        m.put("quiet", "t=G4 关闭后再静默 24h");
        m.put("shapes", Map.of(
                "K0", "已结清 12%", "K1", "排队中 10%", "K2", "执行中·租约健康 15%",
                "K3", "租约过期·僵尸执行 13%", "K4", "结果未知·T+1 定案 18%",
                "K5", "异步终态·等回调 22%(其中 10% 回调永久丢失)", "K6", "账外调用 10%"));
        return m;
    }

    public List<CloseSim.MatrixRow> close() {
        return CloseSim.matrix();
    }

    public List<SealSim.Row> seal() {
        return SealSim.rows();
    }

    public List<QuietSim.Row> quiet() {
        return QuietSim.rows();
    }

    public List<TombstoneSim.Row> tombstone() {
        return TombstoneSim.rows();
    }

    public List<Map<String, Object>> shapes() {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Shape s : Shape.values()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", s.name());
            m.put("code", s.name().substring(0, 2));
            m.put("label", s.label());
            m.put("weight", s.weight());
            m.put("desc", s.desc());
            out.add(m);
        }
        return out;
    }

    public List<Map<String, Object>> rules() {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Rule r : Rule.values()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", r.name());
            m.put("code", r.code());
            m.put("label", r.label());
            m.put("adds", r.adds());
            m.put("misses", r.misses());
            out.add(m);
        }
        return out;
    }

    /** 交互回放:选一种在途形态 + 一档口径,跑第 attempt 个该形态的版本。 */
    public CloseSim.ReplayResult replay(String shape, String rule, Integer attempt) {
        Shape s = Shape.valueOf(shape);
        Rule r = Rule.valueOf(rule);
        int want = attempt == null ? 0 : Math.max(0, attempt);
        int idx = -1;
        int seen = 0;
        for (int i = 0; i < CloseSim.EPISODES; i++) {
            if (CloseSim.shapeOf(i) == s) {
                if (seen == want) {
                    idx = i;
                    break;
                }
                seen++;
            }
        }
        if (idx < 0) {
            idx = 0;
        }
        return CloseSim.replay(idx, s, r);
    }

    public String text(String table) {
        return switch (table) {
            case "close" -> CloseSim.formatMatrix(close());
            case "seal" -> SealSim.format(seal());
            case "quiet" -> QuietSim.format(quiet());
            case "tombstone" -> TombstoneSim.format(tombstone());
            default -> "unknown table: " + table;
        };
    }
}
