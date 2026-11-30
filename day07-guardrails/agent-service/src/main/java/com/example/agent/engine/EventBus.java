package com.example.agent.engine;

import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 每个 run 一条 SSE 流。
 *
 * <p>这里有个必须处理的时间差:前端是"先 POST 创建 run,再订阅事件流",
 * 而 run 一创建就开始跑了。如果只推不缓存,订阅之前的几条事件会永久丢失,
 * 前端看到的第一条就是"审批已通过",却不知道审批是谁要的。
 * 所以每条事件都进 history,订阅时先回放再直播。
 */
@Component
public class EventBus {

    private final Map<String, List<RunEvent>> history = new ConcurrentHashMap<>();
    private final Map<String, List<SseEmitter>> emitters = new ConcurrentHashMap<>();
    private final AtomicLong seq = new AtomicLong();

    public RunEvent publish(String runId, String type, Map<String, Object> payload) {
        RunEvent event = new RunEvent(seq.incrementAndGet(), System.currentTimeMillis(), type, payload);
        history.computeIfAbsent(runId, key -> new CopyOnWriteArrayList<>()).add(event);
        for (SseEmitter emitter : emitters.getOrDefault(runId, List.of())) {
            try {
                emitter.send(SseEmitter.event().name(type).data(event));
            } catch (IOException | IllegalStateException e) {
                emitter.completeWithError(e);
                removeEmitter(runId, emitter);
            }
        }
        if ("run_finished".equals(type)) {
            for (SseEmitter emitter : emitters.getOrDefault(runId, List.of())) {
                emitter.complete();
            }
            emitters.remove(runId);
        }
        return event;
    }

    public SseEmitter subscribe(String runId) {
        SseEmitter emitter = new SseEmitter(0L);
        List<RunEvent> past = history.getOrDefault(runId, List.of());
        boolean finished = false;
        for (RunEvent event : past) {
            try {
                emitter.send(SseEmitter.event().name(event.type()).data(event));
                if ("run_finished".equals(event.type())) {
                    finished = true;
                }
            } catch (IOException e) {
                emitter.completeWithError(e);
                return emitter;
            }
        }
        if (finished) {
            emitter.complete();
            return emitter;
        }
        emitters.computeIfAbsent(runId, key -> new CopyOnWriteArrayList<>()).add(emitter);
        emitter.onCompletion(() -> removeEmitter(runId, emitter));
        emitter.onTimeout(() -> removeEmitter(runId, emitter));
        emitter.onError(error -> removeEmitter(runId, emitter));
        return emitter;
    }

    public List<RunEvent> historyOf(String runId) {
        return List.copyOf(history.getOrDefault(runId, List.of()));
    }

    private void removeEmitter(String runId, SseEmitter emitter) {
        List<SseEmitter> list = emitters.get(runId);
        if (list != null) {
            list.remove(emitter);
        }
    }
}
