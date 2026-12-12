package com.example.toolrag.cache;

/** 请求里的一段可缓存前缀:一个稳定 key + 它占的 token 数。 */
public record Seg(String key, int tokens) {
}
