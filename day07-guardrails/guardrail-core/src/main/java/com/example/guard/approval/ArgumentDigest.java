package com.example.guard.approval;

import com.example.guard.policy.Amounts;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 把工具参数翻译成"人能核对"的几行字。
 *
 * <p>审批卡片最容易做错的地方,是把 JSON 原样丢给人看:
 * <pre>{"orderId":"ORD-100234","amount":2990.00,"reason":"客户要求"}</pre>
 * 人看到的是三个字段,看不出"这笔钱比订单实付多了 10 倍"。
 * 卡片要回答的是"这笔操作会造成什么后果",不是"参数长什么样"。
 */
public record ArgumentDigest(String headline, List<Line> lines) {

    public record Line(String label, String value, boolean highlight) {
    }

    public static ArgumentDigest describe(String tool, Map<String, Object> args) {
        Map<String, Object> a = args == null ? Map.of() : args;
        List<Line> lines = new ArrayList<>();
        String headline;

        switch (tool) {
            case "refundOrder" -> {
                headline = "向订单 " + text(a.get("orderId")) + " 发起退款";
                BigDecimal amount = Amounts.parse(a.get("amount")).orElse(null);
                lines.add(new Line("退款金额", Amounts.display(amount), true));
                lines.add(new Line("退款原因", text(a.get("reason")), false));
                if (a.get("orderPaid") != null) {
                    BigDecimal paid = Amounts.parse(a.get("orderPaid")).orElse(null);
                    if (paid != null && amount != null) {
                        boolean over = amount.compareTo(paid) > 0;
                        lines.add(new Line("订单实付", Amounts.display(paid), over));
                        if (over) {
                            lines.add(new Line("差额", "退款额超过实付 " + Amounts.display(amount.subtract(paid)), true));
                        }
                    }
                }
            }
            case "updatePayeeAccount" -> {
                headline = "修改商户 " + text(a.get("merchantId")) + " 的收款账户";
                lines.add(new Line("新收款账号", maskAccount(text(a.get("account"))), true));
                lines.add(new Line("开户行", text(a.get("bank")), false));
                lines.add(new Line("变更生效", "下一笔结算立即生效,历史结算不受影响", true));
            }
            case "deleteCustomer" -> {
                headline = "删除客户 " + text(a.get("customerId")) + " 的全部数据";
                lines.add(new Line("删除范围", text(a.get("scope")), true));
                lines.add(new Line("可恢复", "否。该操作不可逆", true));
            }
            case "sendBatchNotice" -> {
                headline = "向人群包 " + text(a.get("segment")) + " 群发通知";
                lines.add(new Line("预计人数", text(a.get("count")), true));
                lines.add(new Line("文案摘要", text(a.get("message")), false));
            }
            case "queryOrder" -> {
                headline = "查询订单 " + text(a.get("orderId"));
                lines.add(new Line("只读", "不会修改任何数据", false));
            }
            default -> {
                headline = "调用工具 " + tool;
                for (Map.Entry<String, Object> entry : a.entrySet()) {
                    lines.add(new Line(entry.getKey(), text(entry.getValue()), false));
                }
            }
        }
        return new ArgumentDigest(headline, List.copyOf(lines));
    }

    public String toText() {
        StringBuilder sb = new StringBuilder(headline);
        for (Line line : lines) {
            sb.append("\n  ").append(line.label()).append(": ").append(line.value());
        }
        return sb.toString();
    }

    private static String text(Object value) {
        return value == null ? "-" : String.valueOf(value);
    }

    private static String maskAccount(String account) {
        if (account == null || account.length() <= 8) {
            return account;
        }
        return account.substring(0, 4) + " **** " + account.substring(account.length() - 4);
    }
}
