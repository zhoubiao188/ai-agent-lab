package com.example.settle.saga;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Saga 里的一个步骤:做什么、失败了怎么撤。
 *
 * @param stepId           步骤标识,和 sagaId 一起构成幂等键
 * @param tool             正向调用的工具名
 * @param args             正向参数
 * @param kind             可补偿 / 不可补偿
 * @param compensationTool 补偿工具名;不可补偿步骤为 null
 * @param compensationArgs 补偿参数模板,执行时会和正向返回值合并(正向值在前)
 * @param movesFunds       这一步是否真的动了钱,对账只关心动钱的步骤
 */
public record SagaStep(String stepId,
                       String tool,
                       Map<String, Object> args,
                       StepKind kind,
                       String compensationTool,
                       Map<String, Object> compensationArgs,
                       boolean movesFunds) {

    public static SagaStep reversible(String stepId, String tool, Map<String, Object> args,
                                      String compensationTool, Map<String, Object> compensationArgs) {
        return new SagaStep(stepId, tool, args, StepKind.REVERSIBLE,
                compensationTool, compensationArgs, false);
    }

    public static SagaStep reversibleFunds(String stepId, String tool, Map<String, Object> args,
                                           String compensationTool, Map<String, Object> compensationArgs) {
        return new SagaStep(stepId, tool, args, StepKind.REVERSIBLE,
                compensationTool, compensationArgs, true);
    }

    public static SagaStep irreversible(String stepId, String tool, Map<String, Object> args) {
        return new SagaStep(stepId, tool, args, StepKind.IRREVERSIBLE, null, Map.of(), false);
    }

    /** 补偿参数 = 正向返回值(拿 txnId 之类的句柄)+ 声明的模板(覆盖同名字段)。 */
    public Map<String, Object> compensationArgsWith(Map<String, Object> forwardPayload) {
        Map<String, Object> merged = new LinkedHashMap<>();
        if (forwardPayload != null) {
            merged.putAll(forwardPayload);
        }
        merged.putAll(compensationArgs);
        // 钱相关步骤的补偿必须带原始金额,避免补偿方自己算
        if (movesFunds && args.containsKey("amount")) {
            merged.put("amount", args.get("amount"));
        }
        return merged;
    }

    public boolean compensable() {
        return kind == StepKind.REVERSIBLE && compensationTool != null;
    }
}
