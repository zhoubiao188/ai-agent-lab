package com.example.settle.saga;

/** 一次步骤调用的结果。 */
public record StepOutcome(String stepId,
                          String tool,
                          StepStatus status,
                          int attempts,
                          long elapsedMillis,
                          String idempotencyKey,
                          String message) {

    public boolean succeeded() {
        return status == StepStatus.SUCCEEDED;
    }
}
