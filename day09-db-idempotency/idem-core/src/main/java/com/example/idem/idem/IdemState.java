package com.example.idem.idem;

/**
 * 幂等记录的状态。
 *
 * <p>IN_PROGRESS 是三者里最容易被省掉的一个,也是最容易引出事故的一个:
 * 省掉它,两个并发请求在"都插进去了"和"都没插进去"之间就没有中间态,
 * 结果就是两个都执行业务 —— 因为查不到记录,就默认"没人做过"。
 */
public enum IdemState {
    IN_PROGRESS,
    COMPLETED,
    FAILED
}
