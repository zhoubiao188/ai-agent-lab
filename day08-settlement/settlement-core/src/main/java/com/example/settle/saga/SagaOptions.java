package com.example.settle.saga;

/**
 * 执行策略。评测里对比的几个配置,就是这几个开关的不同组合。
 *
 * @param writeAheadIntent       调用前先落意图(否则"钱出去了系统不知道")
 * @param maxAttempts            正向步骤最多尝试几次(只对可重试错误生效)
 * @param compensate             失败后是否逆序补偿
 * @param maxCompensationAttempts 补偿最多尝试几次,超了进死信
 * @param timeoutAsFailure       把超时当失败(危险开关,评测里专门验证它的代价)
 */
public record SagaOptions(boolean writeAheadIntent,
                          int maxAttempts,
                          boolean compensate,
                          int maxCompensationAttempts,
                          boolean timeoutAsFailure) {

    public static SagaOptions bare() {
        return new SagaOptions(false, 1, false, 0, true);
    }

    public static SagaOptions retryOnly() {
        return new SagaOptions(false, 3, false, 0, true);
    }

    public static SagaOptions intentOnly() {
        return new SagaOptions(true, 3, false, 0, true);
    }

    public static SagaOptions withCompensation() {
        return new SagaOptions(true, 3, true, 3, true);
    }

    /** 超时不补偿,挂起等对账。 */
    public static SagaOptions correct() {
        return new SagaOptions(true, 3, true, 3, false);
    }
}
