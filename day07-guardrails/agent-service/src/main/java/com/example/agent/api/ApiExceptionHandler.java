package com.example.agent.api;

import com.example.guard.approval.ApprovalException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.Map;

@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler(ApprovalException.class)
    public ResponseEntity<Map<String, Object>> approval(ApprovalException e) {
        // 自审、重复决定、单据不存在,都是"请求合法但业务不允许",用 409 而不是 500
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(Map.of("code", e.code(), "message", e.getMessage()));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, Object>> badRequest(IllegalArgumentException e) {
        return ResponseEntity.badRequest()
                .body(Map.of("code", "BAD_REQUEST", "message", String.valueOf(e.getMessage())));
    }
}
