package com.example.guard.approval;

/** 审批链路里的业务异常:调用方需要知道"是规则拦的"还是"人拦的"。 */
public class ApprovalException extends RuntimeException {

    private final String code;

    public ApprovalException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String code() {
        return code;
    }
}
