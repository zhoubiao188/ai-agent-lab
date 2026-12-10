package com.example.idem.order;

/**
 * 业务拒绝。带一个 HTTP 语义的 code,因为最终它要变成响应码:
 * 409 表示"你再来一次也没用",503 表示"等一下再来可能有用"。
 * 这两个混在一起,客户端就只会盲目重试。
 */
public class BusinessException extends RuntimeException {

    private final int code;

    public BusinessException(int code, String message) {
        super(message);
        this.code = code;
    }

    public int code() {
        return code;
    }
}
