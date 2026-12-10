package com.example.life.bench;

/**
 * 键策略评测结果。三个数字对应三种错法:
 *
 * <p>overCharged —— 该拦没拦。一个意图扣了两次钱。
 * <p>falseReject —— 不该拦乱拦。用户真想买两次,第二次被判成重复。
 * <p>wrongAmount —— 拦是拦住了,但拿旧答案糊了一个已经改过的请求。
 */
public record KeyRow(
        String strategy,
        int intents,
        int attempts,
        int overCharged,
        int dupFromReplan,
        int dupFromRecreate,
        int falseReject,
        int wrongAmount,
        int correctedRejected,
        int blocked422,
        int doubleNotify,
        int ok
) {

    public int errors() {
        return overCharged + falseReject + wrongAmount;
    }
}
