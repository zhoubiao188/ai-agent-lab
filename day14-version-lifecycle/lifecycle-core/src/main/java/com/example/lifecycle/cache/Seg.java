package com.example.lifecycle.cache;

/** 前缀链上的一段:key(内容指纹)+ 它占的 token 数。 */
public record Seg(String key, int tokens) {
}
