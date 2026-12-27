package com.example.close.domain;

/**
 * 封口那一刻,「最后一笔在途调用」的七种真实形态。
 *
 * <p>weight 是 1,000 个待回收版本里的占比(合计 100)。每个版本恰好有一笔「最后的在途调用」,
 * 形态按权重分层抽样:120 个已结清、100 个排队中、150 个执行中……
 */
public enum Shape {
    K0_DONE("已结清", 12, "调用已拿到终态并落库,不会再有任何事件"),
    K1_QUEUED("排队中", 10, "还在排空队列里等着被执行"),
    K2_RUNNING("执行中·租约健康", 15, "已被取走正在执行,租约还在续期"),
    K3_ZOMBIE("租约过期·僵尸执行", 13, "租约已过期、心跳已停,但线程还活着,迟早会在通道落地扣款"),
    K4_UNKNOWN("结果未知·T+1 定案", 18, "回执超时,通道要等结算文件(最晚 T+1)才能给出终态"),
    K5_CALLBACK("异步终态·等回调", 22, "通道已受理,只有回调或对账查询才知道成没成(10% 的回调永久丢失)"),
    K6_UNRECORDED("账外调用", 10, "受理之后、写账本之前进程崩了:不在任何清单里,只有通道按前缀扫键才看得见");

    private final String label;
    private final int weight;
    private final String desc;

    Shape(String label, int weight, String desc) {
        this.label = label;
        this.weight = weight;
        this.desc = desc;
    }

    public String label() {
        return label;
    }

    public int weight() {
        return weight;
    }

    public String desc() {
        return desc;
    }
}
