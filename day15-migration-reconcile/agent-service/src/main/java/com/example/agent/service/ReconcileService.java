package com.example.agent.service;

import com.example.reconcile.bench.DrainRow;
import com.example.reconcile.bench.DriftRow;
import com.example.reconcile.bench.MatrixRow;
import com.example.reconcile.bench.MigrationBench;
import com.example.reconcile.bench.QueryRow;
import com.example.reconcile.domain.Scenario;
import com.example.reconcile.domain.Strategy;
import com.example.reconcile.engine.QueryPolicy;
import com.example.reconcile.engine.ReconcileEngine;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 四张表与交互回放。每次请求现算(都是纯内存确定性模拟,毫秒级),没有缓存也没有假数据。 */
@Service
public class ReconcileService {

    private final ReconcileEngine engine = new ReconcileEngine();

    public Map<String, Object> assumptions() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("lines", MigrationBench.assumptions());
        m.put("perCell", MigrationBench.PER_CELL);
        m.put("events", MigrationBench.PER_CELL * Scenario.values().length * Strategy.values().length);
        return m;
    }

    public List<MatrixRow> matrix() {
        return MigrationBench.matrix();
    }

    public List<QueryRow> queryTimeout() {
        return MigrationBench.queryTimeout();
    }

    public List<DrainRow> drain() {
        return MigrationBench.drainScan();
    }

    public List<DriftRow> drift() {
        return MigrationBench.driftTable();
    }

    public List<Map<String, Object>> scenarios() {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Scenario s : Scenario.values()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", s.name());
            m.put("label", s.label());
            m.put("drift", s.drift().name());
            m.put("applied", s.applied());
            m.put("recordPresent", s.recordPresent());
            m.put("tool", s.tool());
            m.put("amountCents", s.amountCents());
            m.put("resumes", s.resumes());
            m.put("idemCapable", s.idemCapable());
            out.add(m);
        }
        return out;
    }

    public List<Map<String, Object>> strategies() {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Strategy s : Strategy.values()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", s.name());
            m.put("code", s.code());
            m.put("label", s.label());
            m.put("desc", s.desc());
            out.add(m);
        }
        return out;
    }

    public List<Map<String, Object>> policies() {
        List<Map<String, Object>> out = new ArrayList<>();
        for (QueryPolicy p : QueryPolicy.values()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", p.name());
            m.put("code", p.code());
            m.put("label", p.label());
            m.put("shape", p.shape());
            out.add(m);
        }
        return out;
    }

    public ReconcileEngine.EventResult replay(String scenario, String strategy,
                                               double timeoutRate, String policy) {
        Scenario sc = Scenario.valueOf(scenario);
        Strategy st = Strategy.valueOf(strategy);
        QueryPolicy qp = policy == null || policy.isBlank() ? QueryPolicy.P4_RETRY_SAME_KEY : QueryPolicy.valueOf(policy);
        return engine.run(sc, st, timeoutRate, 20261226L, qp);
    }

    public String text(String table) {
        return switch (table) {
            case "matrix" -> MigrationBench.formatMatrix(matrix());
            case "query" -> MigrationBench.formatQuery(queryTimeout());
            case "drain" -> MigrationBench.formatDrain(drain());
            case "drift" -> MigrationBench.formatDrift(drift());
            default -> "unknown table: " + table;
        };
    }
}
