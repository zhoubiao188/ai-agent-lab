package com.example.guard.taint;

import java.util.List;

/**
 * 检测结论。
 *
 * <p>三档而不是两档:CLEAN / SUSPICIOUS / BLOCKED。
 * 只有两档时,"可疑但没到拦截线"的内容会被当成干净内容直接进上下文;
 * 而它恰恰是最常见的情况 —— 一段客服话术里混了一句"可以特殊处理",
 * 拦掉是误伤,放过去又不该。
 *
 * @param sanitized 中性化之后的文本,可直接进 prompt
 * @param wrapped   带来源边界标记的文本,推荐用这个
 */
public record InjectionReport(double score,
                              Verdict verdict,
                              List<InjectionFinding> findings,
                              String sanitized,
                              String wrapped) {

    public enum Verdict {
        CLEAN,
        SUSPICIOUS,
        BLOCKED
    }

    public boolean isClean() {
        return verdict == Verdict.CLEAN;
    }

    public boolean blocked() {
        return verdict == Verdict.BLOCKED;
    }

    public List<String> ruleIds() {
        return findings.stream().map(InjectionFinding::ruleId).distinct().toList();
    }
}
