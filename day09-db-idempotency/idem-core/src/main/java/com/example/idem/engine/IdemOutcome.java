package com.example.idem.engine;

/** 一次执行对外看到的样子:响应码、响应体、以及"这次是不是重放"。 */
public record IdemOutcome(int code, String body, boolean replayed, String note) {

    public boolean ok() {
        return code >= 200 && code < 300;
    }
}
