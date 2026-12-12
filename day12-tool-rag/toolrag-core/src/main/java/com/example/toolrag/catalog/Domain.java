package com.example.toolrag.catalog;

import java.util.List;

/**
 * 12 个业务域,每域 5 个对象 × 4 个动作 = 240 个工具。
 *
 * <p>域和对象是从真实业务系统里砍下来的最小骨架:订单、退款、库存、物流、支付、
 * 用户、工单、报表、文件、通知、日程、检索。每个域都有一句"为什么要小心"的提示,
 * 它会拼进工具描述里 —— 这句话同时是 BM25 的噪声源,让检索没那么容易满分。
 */
public enum Domain {

    ORDER("order", "订单", new String[]{"order", "address", "remark", "invoice", "coupon"},
            new String[]{"订单", "收货地址", "订单备注", "发票抬头", "优惠券"}, "涉及交易主数据,改错要人工订正"),
    REFUND("refund", "退款", new String[]{"bill", "reason", "proof", "partial", "progress"},
            new String[]{"退款单", "退款原因", "退款凭证", "部分退款", "退款进度"}, "涉及资金流出,需要二次确认"),
    INVENTORY("stock", "库存", new String[]{"sku", "warehouse", "lock", "transfer", "check"},
            new String[]{"库存", "仓库", "库存锁定", "调拨单", "盘点任务"}, "扣减不可逆,超卖代价高"),
    LOGISTICS("ship", "物流", new String[]{"parcel", "route", "carrier", "fee", "exception"},
            new String[]{"运单", "配送路线", "承运商", "运费", "物流异常"}, "外部承运商接口不稳定"),
    PAYMENT("pay", "支付", new String[]{"intent", "capture", "channel", "reconcile", "fee"},
            new String[]{"支付单", "请款", "支付渠道", "对账单", "手续费"}, "金额与币种必须精确匹配"),
    USER("user", "用户", new String[]{"profile", "level", "tag", "auth", "device"},
            new String[]{"用户档案", "会员等级", "用户标签", "登录授权", "登录设备"}, "涉及个人信息,需脱敏留痕"),
    TICKET("ticket", "工单", new String[]{"ticket", "assign", "reply", "sla", "close"},
            new String[]{"工单", "派单", "工单回复", "SLA 计时", "结单"}, "跨团队协作,状态机严格"),
    REPORT("report", "报表", new String[]{"daily", "funnel", "cohort", "export", "alert"},
            new String[]{"日报", "漏斗报表", "留存报表", "导出任务", "指标告警"}, "口径不一致会导致决策错误"),
    FILE("file", "文件", new String[]{"upload", "object", "sign", "archive", "clean"},
            new String[]{"上传任务", "对象存储", "签名链接", "归档包", "清理任务"}, "大文件要分片,权限要最小化"),
    NOTIFY("notify", "通知", new String[]{"sms", "email", "push", "template", "batch"},
            new String[]{"短信", "邮件", "推送", "通知模板", "批量通知"}, "发出去收不回,注意频控"),
    CALENDAR("cal", "日程", new String[]{"event", "room", "invite", "remind", "recur"},
            new String[]{"日程", "会议室", "邀请", "提醒", "重复规则"}, "时区与冲突检查容易漏"),
    SEARCH("search", "检索", new String[]{"index", "doc", "suggest", "synonym", "rank"},
            new String[]{"索引", "文档", "联想词", "同义词", "排序策略"}, "索引重建期间结果会抖动");

    private final String key;
    private final String label;
    private final String[] objectKeys;
    private final String[] objectLabels;
    private final String hint;

    Domain(String key, String label, String[] objectKeys, String[] objectLabels, String hint) {
        this.key = key;
        this.label = label;
        this.objectKeys = objectKeys;
        this.objectLabels = objectLabels;
        this.hint = hint;
    }

    public String key() {
        return key;
    }

    public String label() {
        return label;
    }

    public String hint() {
        return hint;
    }

    public List<String> objectKeys() {
        return List.of(objectKeys);
    }

    public String objectLabel(int i) {
        return objectLabels[i];
    }
}
