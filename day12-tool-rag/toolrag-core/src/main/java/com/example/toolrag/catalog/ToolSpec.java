package com.example.toolrag.catalog;

import java.util.List;

/**
 * 一个工具的可序列化形态。
 *
 * <p>{@code tokens} 是"把这个工具的 name + description + JSON Schema 塞进请求"
 * 大致要占的输入 token 数,按 描述字符数 + 参数个数 × 16 + 32 估算。
 * 真实项目里应该用 tokenizer 数,这里只要相对大小可信就够。
 *
 * <p>{@code family} 是"同族"标识:同一个对象的 增/查/改/撤 四个动作共享一个 family。
 * 同族工具同时在上下文里,是模型选错动词的主要来源 —— 后面实验里会单独拆出来。
 */
public record ToolSpec(
        String id,
        String name,
        String domainKey,
        String domainLabel,
        String verb,
        String family,
        String objectLabel,
        String desc,
        int params,
        int tokens,
        List<String> triggers) {

    /** 工具在 prompt 里的最小指纹:顺序敏感的缓存按这个串比对。 */
    public String fingerprint() {
        return id + "#" + tokens;
    }
}
