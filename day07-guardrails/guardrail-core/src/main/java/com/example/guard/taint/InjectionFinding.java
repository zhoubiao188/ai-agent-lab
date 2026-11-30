package com.example.guard.taint;

/**
 * 一条注入证据。
 *
 * <p>evidence 里放原文片段(截断到 60 字),而不是只放规则编号 ——
 * 复盘时人要能一眼看到"模型到底读到了什么",否则"检出"只是个数字。
 */
public record InjectionFinding(String ruleId, String label, Severity severity, double weight, String evidence) {

    public enum Severity {
        HIGH, MEDIUM, LOW
    }
}
