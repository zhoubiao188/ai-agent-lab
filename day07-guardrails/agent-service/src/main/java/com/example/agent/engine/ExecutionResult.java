package com.example.agent.engine;

import com.example.guard.policy.PolicyDecision;
import com.example.guard.taint.InjectionReport;

import java.util.Map;

/**
 * 一次"带闸门"的工具调用结果。
 *
 * <p>status 单独拿出来,是为了让前端和评测都能一眼区分
 * 「规则拒绝」「人拒绝」「超时」「参数被改」「真的执行了」——
 * 这五种在监控上必须是五个数,合成一个"失败"就没法定位了。
 */
public record ExecutionResult(String status,
                              String detail,
                              PolicyDecision decision,
                              InjectionReport injection,
                              Map<String, Object> output,
                              String approvalId) {

    public boolean executed() {
        return "EXECUTED".equals(status);
    }
}
