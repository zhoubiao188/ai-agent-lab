package com.example.guard.policy;

import java.math.BigDecimal;
import java.util.Optional;

/**
 * 金额解析。看着像小事,但它是这一类事故最常见的入口:
 *
 * <ul>
 *   <li>"299.00" → 299</li>
 *   <li>"¥1,299" → 1299</li>
 *   <li>"299元" → 299</li>
 *   <li>"1.2e3" → 拒绝(科学计数法不认,宁可交给人看)</li>
 *   <li>"-100" → 能解析,但符号由调用方判断</li>
 * </ul>
 *
 * <p>为什么不用 {@code Double.parseDouble}:浮点会把 0.1+0.2 变成 0.30000000000000004,
 * 金额比较一旦踩到边界,审批结论会随机器不同而不同。
 */
public final class Amounts {

    private Amounts() {
    }

    public static Optional<BigDecimal> parse(Object raw) {
        if (raw == null) {
            return Optional.empty();
        }
        if (raw instanceof Number number) {
            try {
                return Optional.of(new BigDecimal(number.toString()).stripTrailingZeros());
            } catch (NumberFormatException e) {
                return Optional.empty();
            }
        }
        String text = String.valueOf(raw)
                .replace("¥", "")
                .replace("￥", "")
                .replace(",", "")
                .replace("，", "")
                .replace("元", "")
                .trim();
        if (text.isEmpty() || text.contains("e") || text.contains("E")) {
            return Optional.empty();
        }
        try {
            return Optional.of(new BigDecimal(text).stripTrailingZeros());
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }

    public static String display(BigDecimal amount) {
        if (amount == null) {
            return "-";
        }
        return "¥" + amount.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString();
    }
}
