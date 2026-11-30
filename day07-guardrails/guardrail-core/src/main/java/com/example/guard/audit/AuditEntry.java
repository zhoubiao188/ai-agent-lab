package com.example.guard.audit;

import java.time.Instant;
import java.util.Map;

/**
 * 一条审计记录。hash = sha256(prevHash | seq | at | type | actor | subject | detail)。
 *
 * <p>只追加,不改写。某一条被改,后面所有 hash 全对不上。
 */
public record AuditEntry(long seq,
                         Instant at,
                         String type,
                         String actor,
                         String subject,
                         Map<String, Object> detail,
                         String prevHash,
                         String hash) {
}
