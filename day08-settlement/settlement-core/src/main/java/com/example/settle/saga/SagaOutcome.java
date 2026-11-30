package com.example.settle.saga;

import java.util.List;

/** 一次 Saga 跑完的账:正向步骤、补偿步骤、人工待办、调用次数。 */
public record SagaOutcome(String sagaId,
                          SagaState state,
                          List<StepOutcome> forward,
                          List<StepOutcome> compensations,
                          List<String> manualTasks,
                          int calls,
                          long elapsedMillis,
                          String reason) {

    public boolean committed() {
        return state == SagaState.COMMITTED;
    }
}
