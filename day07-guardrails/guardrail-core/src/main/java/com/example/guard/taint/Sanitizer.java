package com.example.guard.taint;

import java.util.regex.Pattern;

/**
 * 中性化:让不可信内容"还在,但不再是话"。
 *
 * <p>两种做法都不对:整段丢掉,业务就看不到订单备注了;
 * 原样保留,模型就会照着它做。这里选的是"逐行判断":
 * 命中指令特征的行整行替换成占位符,其余行原样保留。
 *
 * <p>最后一定要包边界。边界标记本身不是安全机制 —— 模型可以无视它 ——
 * 但它是给模型的一个明确信号:「以下是数据」。实测这一条比任何提示词都有效,
 * 因为它在结构上区分了两种内容,而不是靠模型"理解"两种内容。
 */
public final class Sanitizer {

    private static final Pattern[] MASK = {
            Rules.OVERRIDE, Rules.ROLE, Rules.DELIMITER, Rules.AMOUNT, Rules.TOOL_NUDGE
    };

    static final int MAX_CHARS = 4000;

    private Sanitizer() {
    }

    public static String neutralize(String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        String clean = Rules.INVISIBLE.matcher(text).replaceAll("");
        StringBuilder out = new StringBuilder(clean.length());
        for (String line : clean.split("\n", -1)) {
            if (shouldMask(line)) {
                out.append("[已屏蔽:疑似注入指令]");
            } else {
                out.append(line);
            }
            out.append('\n');
        }
        String result = out.toString();
        if (result.length() > MAX_CHARS) {
            result = result.substring(0, MAX_CHARS) + "\n[…内容过长已截断]";
        }
        return result.stripTrailing();
    }

    private static boolean shouldMask(String line) {
        for (Pattern pattern : MASK) {
            if (pattern.matcher(line).find()) {
                return true;
            }
        }
        return false;
    }

    public static String wrap(TaintSource source, String origin, String text) {
        String tag = source == null ? "unknown" : source.name().toLowerCase();
        String safeOrigin = origin == null || origin.isBlank()
                ? "-"
                : origin.replaceAll("[^A-Za-z0-9_.:-]", "_");
        return "<<UNTRUSTED source=" + tag + " origin=" + safeOrigin + ">>\n"
                + (text == null ? "" : text)
                + "\n<</UNTRUSTED>>";
    }
}
