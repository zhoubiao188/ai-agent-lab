package com.example.agent.api;

/** 一次手动触发:在第几步、注入哪种故障、用哪种恢复配置。 */
public record RunRequest(String sagaId,
                         String orderId,
                         String faultStep,
                         String faultMode,
                         String config,
                         String amount) {

    public String sagaIdOrDefault(int index) {
        return sagaId == null || sagaId.isBlank() ? String.format("S%03d", index) : sagaId;
    }

    public String orderIdOrDefault(int index) {
        return orderId == null || orderId.isBlank() ? "ORD-" + (100000 + index) : orderId;
    }

    public String amountOrDefault() {
        return amount == null || amount.isBlank() ? "299.00" : amount;
    }

    public String configOrDefault() {
        return config == null || config.isBlank() ? "C4" : config;
    }
}
