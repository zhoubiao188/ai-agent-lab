package com.example.settle.journal;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;

/**
 * 内存版追加日志。真实实现换成 Kafka 分区日志或一张 append-only 表,
 * 语义是一样的:seq 单调递增、只追加、按 sagaId 分区回放。
 */
public final class SagaJournal {

    private final AtomicLong seq = new AtomicLong();
    private final List<JournalEvent> events = new ArrayList<>();

    public synchronized JournalEvent append(String sagaId,
                                            String stepId,
                                            EventType type,
                                            String tool,
                                            String idempotencyKey,
                                            Map<String, Object> args,
                                            Map<String, Object> payload,
                                            String note) {
        JournalEvent event = new JournalEvent(seq.incrementAndGet(), sagaId, stepId, type, tool,
                idempotencyKey, args == null ? Map.of() : Map.copyOf(args),
                payload == null ? Map.of() : Map.copyOf(payload), note == null ? "" : note,
                System.currentTimeMillis());
        events.add(event);
        return event;
    }

    public synchronized List<JournalEvent> all() {
        return List.copyOf(events);
    }

    public synchronized List<JournalEvent> ofSaga(String sagaId) {
        return events.stream().filter(e -> e.sagaId().equals(sagaId)).collect(Collectors.toList());
    }

    /** 每个幂等键最后一次落下的"结果类"事件,对账靠它判断内部到底记了什么。 */
    public synchronized Map<String, JournalEvent> lastResultByKey() {
        Map<String, JournalEvent> last = new LinkedHashMap<>();
        for (JournalEvent e : events) {
            if (e.idempotencyKey() == null || e.idempotencyKey().isBlank()) {
                continue;
            }
            switch (e.type()) {
                case STEP_SUCCEEDED, STEP_FAILED, STEP_UNCERTAIN,
                     COMPENSATION_SUCCEEDED, COMPENSATION_FAILED ->
                        last.put(e.idempotencyKey(), e);
                default -> {
                }
            }
        }
        return last;
    }

    public synchronized int size() {
        return events.size();
    }

    public synchronized void clear() {
        events.clear();
        seq.set(0);
    }
}
