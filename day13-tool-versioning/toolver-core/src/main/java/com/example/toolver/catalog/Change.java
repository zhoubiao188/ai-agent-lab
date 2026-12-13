package com.example.toolver.catalog;

/**
 * 一次发布里的一个变更。
 *
 * <p>{@code day} 是"这个改动什么时候合进主干",不是"什么时候推给用户"。
 * 这两个时间点分开,是变更窗口能生效的前提:改动可以每天合,但版本按周发。
 */
public record Change(int day, ChangeType type, String targetId) {

    public String label() {
        return "D" + day + " " + type + " " + targetId;
    }
}
