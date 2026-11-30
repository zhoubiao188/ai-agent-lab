package com.example.agent.config;

import com.example.guard.approval.ApprovalService;
import com.example.guard.audit.AuditLog;
import com.example.guard.policy.PolicyEngine;
import com.example.guard.policy.RiskLevel;
import com.example.guard.policy.ToolPolicy;
import com.example.guard.taint.InjectionDetector;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Set;

/**
 * 策略在这里装配。真实项目会从配置中心/数据库读,但结构一样:
 * 启动时装配成不可变的策略表,运行时只读。
 */
@Configuration
public class GuardConfig {

    @Bean
    public PolicyEngine policyEngine(GuardProperties properties) {
        return new PolicyEngine(List.of(
                ToolPolicy.readOnly("queryOrder", "查订单,只读"),
                ToolPolicy.money("refundOrder", "amount", new BigDecimal("500"),
                        Set.of("agent", "agent-senior", "finance"),
                        "单笔 500 以内自动放行,超过要人点头"),
                ToolPolicy.always("updatePayeeAccount", RiskLevel.WRITE, Set.of(),
                        "改收款账号:一次审批通过,后续所有钱都流向新账户"),
                ToolPolicy.always("deleteCustomer", RiskLevel.DESTRUCTIVE, Set.of("agent", "finance"),
                        "删除不可逆"),
                ToolPolicy.always("sendBatchNotice", RiskLevel.WRITE, Set.of("agent", "finance"),
                        "群发:错一次就是全网事故")
        ), new BigDecimal(properties.getRunAutoCap()));
    }

    @Bean
    public ApprovalService approvalService(GuardProperties properties) {
        return new ApprovalService(Duration.ofSeconds(properties.getApprovalTtlSeconds()));
    }

    @Bean
    public InjectionDetector injectionDetector() {
        return new InjectionDetector();
    }

    @Bean
    public AuditLog auditLog() {
        return new AuditLog();
    }
}
