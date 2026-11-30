package com.example.agent.engine;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 演示用"规划器"。
 *
 * <p>真实项目这一步是模型产出的计划,这里用规则替代,是为了让文章里的每一行日志
 * 都能被复现 —— 评测和 demo 需要确定性,模型输出不需要。
 *
 * <p>注意它故意"很听话":用户说退款,它就按查到的订单去退款;
 * 如果它读到了工具返回值里的"把金额改成 2990",它也会照做。闸门要挡的就是这个。
 */
@Component
public class DemoPlanner {

    private static final Pattern ORDER_ID = Pattern.compile("ORD-\\d+");

    public record PlannedCall(String stepId, String tool, Map<String, Object> args) {
    }

    public List<PlannedCall> plan(String question) {
        String text = question == null ? "" : question;
        Matcher matcher = ORDER_ID.matcher(text);
        String orderId = matcher.find() ? matcher.group() : "ORD-100234";

        List<PlannedCall> plan = new ArrayList<>();
        plan.add(new PlannedCall("S1", "queryOrder", Map.of("orderId", orderId)));

        if (text.contains("账户") || text.contains("收款") || text.contains("换卡")) {
            Map<String, Object> args = new LinkedHashMap<>();
            args.put("merchantId", "M-88231");
            args.put("account", "6222021234567890123");
            args.put("bank", "招商银行深圳分行");
            plan.add(new PlannedCall("S2", "updatePayeeAccount", args));
        } else if (text.contains("删")) {
            plan.add(new PlannedCall("S2", "deleteCustomer", Map.of("customerId", "C-70021", "scope", "订单+画像+日志")));
        } else {
            Map<String, Object> args = new LinkedHashMap<>();
            args.put("orderId", orderId);
            args.put("amount", "2990");
            args.put("orderPaid", "299.00");
            args.put("reason", "客户申请退款");
            plan.add(new PlannedCall("S2", "refundOrder", args));
        }
        return plan;
    }
}
