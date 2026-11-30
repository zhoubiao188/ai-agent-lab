package com.example.settle.journal;

import java.util.Map;

/**
 * 一行追加式日志。没有任何 update,只有 append。
 *
 * <p>这样做的原因很实际:崩溃恢复时你只能相信"已经落在磁盘上的顺序",
 * 而不能相信"某条记录被改成了什么状态"。
 */
public record JournalEvent(long seq,
                           String sagaId,
                           String stepId,
                           EventType type,
                           String tool,
                           String idempotencyKey,
                           Map<String, Object> args,
                           Map<String, Object> payload,
                           String note,
                           long atMillis) {

    public boolean funds() {
        return args != null && args.containsKey("amount");
    }
}
