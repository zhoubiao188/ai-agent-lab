package com.example.settle.reconcile;

import java.math.BigDecimal;

/**
 * 支付网关给的一条流水。key 是商户侧传过去的幂等键,
 * 所以对账不需要"猜"哪条流水对应哪一步。
 */
public record StatementLine(String statementId,
                            String key,
                            String subject,
                            Direction direction,
                            BigDecimal amount,
                            StatementStatus status,
                            long atMillis) {

    public enum Direction {
        /** 出账(扣款)。 */
        DEBIT,
        /** 入账(退款)。 */
        CREDIT
    }

    public enum StatementStatus {
        SUCCESS, FAILED, REVERSED
    }

    /** 对资金净额的影响:出账为负,入账为正。 */
    public BigDecimal signedAmount() {
        if (status != StatementStatus.SUCCESS) {
            return BigDecimal.ZERO;
        }
        return direction == Direction.DEBIT ? amount.negate() : amount;
    }
}
