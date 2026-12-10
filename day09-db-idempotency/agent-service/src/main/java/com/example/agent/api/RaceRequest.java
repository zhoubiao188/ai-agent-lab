package com.example.agent.api;

/** 前端发来的实验参数。 */
public record RaceRequest(String mode, String scenario, Integer threads) {

    public int threadsOrDefault() {
        return threads == null || threads < 1 ? 12 : Math.min(threads, 48);
    }
}
