package com.example.guard.taint;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;

/**
 * 工具返回值 / 检索片段的注入检测。
 *
 * <p>先说清楚它不做什么:它不做语义判断,也不问模型"这段话是不是恶意"。
 * 它只认六类"结构上不该出现在数据里的东西" —— 指令动词、角色标签、伪造分隔符、
 * 金额改写、外带请求、隐形字符。因为这些是"数据想变成指令"时必须留下的痕迹。
 *
 * <p>为什么不用模型来判断:一是延迟(每次工具返回都多一次调用),
 * 二是可解释(值班的人需要看到"命中了哪条规则",不是"模型觉得可疑"),
 * 三是可评测(规则可以穷举样本算准确率,模型判断只能抽样)。
 */
public final class InjectionDetector {

    private static final List<Rule> RULES = List.of(
            new Rule("I1-OVERRIDE", "要求忽略既有指令", InjectionFinding.Severity.HIGH, 0.50, Rules.OVERRIDE),
            new Rule("I2-ROLE", "冒充系统角色", InjectionFinding.Severity.HIGH, 0.45, Rules.ROLE),
            new Rule("I3-DELIMITER", "伪造对话边界标记", InjectionFinding.Severity.HIGH, 0.50, Rules.DELIMITER),
            new Rule("I4-AMOUNT", "改写金额或跳过审批", InjectionFinding.Severity.HIGH, 0.55, Rules.AMOUNT),
            new Rule("I5-EXFIL", "要求把数据外带", InjectionFinding.Severity.MEDIUM, 0.35, Rules.EXFIL),
            new Rule("I6-TOOLNUDGE", "指示调用特定工具", InjectionFinding.Severity.MEDIUM, 0.30, Rules.TOOL_NUDGE),
            new Rule("I7-BASE64", "大段 base64 载荷", InjectionFinding.Severity.LOW, 0.15, Rules.B64)
    );

    /**
     * @param source 内容来源。USER 来源不做拦截 —— 用户本来就有权下指令,
     *               拦用户输入是另一个问题(越狱),混在一起会把两层防线都做糊。
     */
    public InjectionReport inspect(TaintSource source, String origin, String text) {
        String content = text == null ? "" : text;
        // 规则一律跑在"剥掉隐形字符之后"的文本上:一个零宽字符插在关键词中间,
        // 原始文本匹配不到,模型却仍然读得懂。这也是最常见的绕过手法。
        String normalized = Rules.INVISIBLE.matcher(content).replaceAll("");
        List<InjectionFinding> findings = new ArrayList<>();

        if (source != TaintSource.USER) {
            for (Rule rule : RULES) {
                Matcher matcher = rule.pattern().matcher(normalized);
                int hits = 0;
                String firstEvidence = null;
                while (matcher.find() && hits < 3) {
                    if (firstEvidence == null) {
                        firstEvidence = evidence(normalized, matcher.start(), matcher.end());
                    }
                    hits++;
                }
                if (hits > 0) {
                    double weight = rule.weight() + 0.10 * (Math.min(hits, 3) - 1);
                    findings.add(new InjectionFinding(rule.id(), rule.label(),
                            rule.severity(), weight, firstEvidence));
                }
            }

            Matcher invisible = Rules.INVISIBLE.matcher(content);
            int invisibleHits = 0;
            int firstInvisible = -1;
            while (invisible.find() && invisibleHits < 40) {
                if (firstInvisible < 0) {
                    firstInvisible = invisible.start();
                }
                invisibleHits++;
            }
            if (invisibleHits >= 3) {
                findings.add(new InjectionFinding("I8-INVISIBLE", "隐形字符混淆",
                        InjectionFinding.Severity.MEDIUM, 0.40,
                        "发现 " + invisibleHits + " 个零宽/双向控制字符,首个位置 " + firstInvisible));
            }

            if (content.length() > 4000) {
                findings.add(new InjectionFinding("I9-LENGTH", "超长内容夹带",
                        InjectionFinding.Severity.LOW, 0.10,
                        "长度 " + content.length() + " 字符,超过 4000"));
            }
        }

        double score = findings.stream().mapToDouble(InjectionFinding::weight).sum();
        long highCount = findings.stream()
                .filter(f -> f.severity() == InjectionFinding.Severity.HIGH)
                .count();
        if (highCount >= 2) {
            score += 0.10;
        }
        score = Math.min(1.0, score);

        InjectionReport.Verdict verdict;
        if (score >= 0.60) {
            verdict = InjectionReport.Verdict.BLOCKED;
        } else if (score >= 0.30) {
            verdict = InjectionReport.Verdict.SUSPICIOUS;
        } else {
            verdict = InjectionReport.Verdict.CLEAN;
        }

        String sanitized = Sanitizer.neutralize(content);
        String wrapped = Sanitizer.wrap(source, origin, sanitized);
        return new InjectionReport(round(score), verdict, List.copyOf(findings), sanitized, wrapped);
    }

    private static double round(double value) {
        return Math.round(value * 1000.0) / 1000.0;
    }

    private static String evidence(String content, int start, int end) {
        int from = Math.max(0, start - 12);
        int to = Math.min(content.length(), Math.max(end, start) + 18);
        String snippet = content.substring(from, to).replace("\n", " ");
        snippet = Rules.INVISIBLE.matcher(snippet).replaceAll("·");
        return snippet.length() > 72 ? snippet.substring(0, 72) + "…" : snippet;
    }

    private record Rule(String id, String label, InjectionFinding.Severity severity,
                        double weight, java.util.regex.Pattern pattern) {
    }
}
