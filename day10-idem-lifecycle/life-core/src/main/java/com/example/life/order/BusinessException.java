package com.example.life.order;

/**
 * 业务失败(4xx)。和系统故障分开,因为它们的幂等语义完全相反:
 * 业务失败要把键**放掉**,系统故障要把键**留着**。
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
