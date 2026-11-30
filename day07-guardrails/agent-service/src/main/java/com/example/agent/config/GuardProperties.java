package com.example.agent.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 闸门配置。审批超时是这里最要紧的一个数:
 * 它决定"人不在的时候,Agent 会等多久",而不是"能不能自己继续"。
 */
@ConfigurationProperties(prefix = "guard")
public class GuardProperties {

    /** 前端必须在这么多毫秒内给出结论,否则按拒绝处理。 */
    private long approvalTimeoutMs = 60_000;

    /** 审批单有效期。过了这个点,昨天的待办就不该还挂在今天的列表里。 */
    private long approvalTtlSeconds = 900;

    /** 单次运行自动放行的总额上限。 */
    private String runAutoCap = "1000";

    /** 评测样本数(每个家族)。 */
    private int benchSamples = 25;

    /** 评测随机种子,固定后结果可复现。 */
    private long benchSeed = 20261130L;

    public long getApprovalTimeoutMs() {
        return approvalTimeoutMs;
    }

    public void setApprovalTimeoutMs(long approvalTimeoutMs) {
        this.approvalTimeoutMs = approvalTimeoutMs;
    }

    public long getApprovalTtlSeconds() {
        return approvalTtlSeconds;
    }

    public void setApprovalTtlSeconds(long approvalTtlSeconds) {
        this.approvalTtlSeconds = approvalTtlSeconds;
    }

    public String getRunAutoCap() {
        return runAutoCap;
    }

    public void setRunAutoCap(String runAutoCap) {
        this.runAutoCap = runAutoCap;
    }

    public int getBenchSamples() {
        return benchSamples;
    }

    public void setBenchSamples(int benchSamples) {
        this.benchSamples = benchSamples;
    }

    public long getBenchSeed() {
        return benchSeed;
    }

    public void setBenchSeed(long benchSeed) {
        this.benchSeed = benchSeed;
    }
}
