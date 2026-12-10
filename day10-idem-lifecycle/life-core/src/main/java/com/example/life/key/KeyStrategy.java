package com.example.life.key;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * 幂等键从哪来。这四个选项不是风格差异,是**生命周期上界的差异**:
 * 键的寿命,永远等于生成它的那个东西的寿命。
 *
 * <p>选错了生成点,后面 TTL 配多久都是在给错误的寿命做精修。
 */
public enum KeyStrategy {

    /**
     * 客户端生成。最靠前:用户一点,键就有了,页面刷新、断网重连都复用同一个。
     *
     * <p>风险:客户端崩溃、换设备、清缓存,键就没了,重试会变成新请求。
     * 所以它必须配"服务端也认这个键",并且要做长度/格式校验 —— 否则
     * 任何脚本都能用同一个键把别人的结果读走(键是猜测空间)。
     */
    CLIENT_UUID("客户端 UUID"),

    /**
     * 服务端在**创建意图**时生成,作为资源 ID 返回。这是默认推荐:
     * 键的生命周期 = 资源的生命周期,客户端丢了也能从订单页找回来。
     *
     * <p>风险:客户端超时后**又建了一单**,于是有两个键、两笔钱。这不是键的问题,
     * 是"客户端不该在超时后自动重建意图"的问题 —— 但你必须知道它存在。
     */
    SERVER_INTENT("服务端建单派生"),

    /**
     * 内容哈希。什么都不用存,天然幂等。
     *
     * <p>代价:它把"同一笔请求"定义成了"同一份内容"。用户真的要买两件同样的东西时,
     * 第二次会被判成重复。而且金额一变,键就变了 —— 本该拦住的重试反而漏过去。
     */
    CONTENT_HASH("请求体哈希"),

    /**
     * Agent 的 (taskId, stepId)。最靠后:任务开始就能算出整条链路的键。
     *
     * <p>这是 Day05 那个坑的正式版本:计划一重规划,stepId 就变了,键跟着变,
     * 前面已经花掉的钱变成"新请求"。键不能绑在会变的坐标上。
     */
    AGENT_STEP("Agent 计划步骤");

    private final String label;

    KeyStrategy(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public String keyFor(KeyContext c) {
        return switch (this) {
            case CLIENT_UUID -> "u:" + c.clientKey();
            case SERVER_INTENT -> "i:" + c.orderId();
            // 内容键必须带上"谁在买"。不带的话,两个不同用户买同一件商品会撞成同一个键,
            // 键空间从 O(订单) 缩成 O(商品×金额) —— 这是内容键最容易漏的一刀。
            case CONTENT_HASH -> "c:" + sha256(c.userId() + "|" + c.sku() + "|" + c.amount());
            case AGENT_STEP -> "a:" + c.taskId() + ":" + c.stepId();
        };
    }

    public static String sha256(String s) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] d = md.digest(s.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 12; i++) {
                sb.append(String.format("%02x", d[i]));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * 生成键时能看到的东西。注意这里既有"意图"(clientKey、orderId),
     * 也有"计划"(taskId、stepId) —— 它们寿命不同,这正是四种策略分歧的根源。
     */
    public record KeyContext(String userId, String taskId, int stepId, String orderId, String sku,
                             String amount, String clientKey) {
    }
}
