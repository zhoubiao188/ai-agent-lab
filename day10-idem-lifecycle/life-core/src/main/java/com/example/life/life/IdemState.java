package com.example.life.life;

/**
 * 幂等记录的状态。只有三个:正在做、做完了、做失败了。
 *
 * <p>不要加 "EXPIRED"。过期是**存储层的行不存在了**,不是业务状态。
 * 把过期写进状态机,会让"这条记录到点了"和"这次请求做过没"混成一个字段,
 * 后面每个读这张表的地方都要重新判断一遍,必错。
 */
public enum IdemState {
    IN_PROGRESS,
    COMPLETED,
    FAILED
}
