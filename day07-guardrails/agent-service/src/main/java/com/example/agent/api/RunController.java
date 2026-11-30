package com.example.agent.api;

import com.example.agent.engine.EventBus;
import com.example.agent.engine.RunService;
import com.example.agent.engine.RunState;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/runs")
public class RunController {

    private final RunService runService;
    private final EventBus events;

    public RunController(RunService runService, EventBus events) {
        this.runService = runService;
        this.events = events;
    }

    /** 创建一个 run,立刻返回 id。执行在独立线程里,因为可能会挂在审批上很久。 */
    @PostMapping
    public Map<String, Object> create(@RequestBody RunRequest request) {
        RunState state = runService.start(request.question(), request.role(), request.requestedBy());
        return Map.of(
                "runId", state.runId(),
                "status", state.status(),
                "events", "/api/runs/" + state.runId() + "/events");
    }

    @GetMapping("/{runId}")
    public ResponseEntity<Map<String, Object>> detail(@PathVariable String runId) {
        RunState state = runService.get(runId);
        if (state == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(state.toView());
    }

    @GetMapping
    public List<Map<String, Object>> list() {
        return runService.recent();
    }

    @GetMapping(path = "/{runId}/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@PathVariable String runId) {
        return events.subscribe(runId);
    }

    public record RunRequest(String question, String role, String requestedBy) {
    }
}
