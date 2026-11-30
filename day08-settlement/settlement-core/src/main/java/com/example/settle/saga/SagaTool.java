package com.example.settle.saga;

import java.util.Map;

/**
 * 一个可以被 Saga 调用的工具。
 *
 * <p>幂等键必须一路传到下游,而不是在本地"记一下调用过"。
 * 本地记的那份在进程重启后没了,下游那笔却还在。
 */
public interface SagaTool {

    String name();

    /**
     * @param args           业务参数
     * @param idempotencyKey 幂等键,由 Saga 派生(sagaId + stepId + 参数摘要)
     */
    ToolResult call(Map<String, Object> args, String idempotencyKey);
}
