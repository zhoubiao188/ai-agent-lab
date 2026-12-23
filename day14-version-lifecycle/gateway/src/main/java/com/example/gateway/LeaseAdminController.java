package com.example.gateway;

import com.example.lifecycle.registry.VersionLifecycleRegistry;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 网关自己的管理口(演示用虚拟时钟):发布、拨表、GC、看状态。
 *
 * <p>真实系统里这三个动作分别是:发布流水线调 release、定时任务每小时调 gc、
 * 时钟就是墙上时钟。这里把它们显式暴露出来,是为了能用 curl 一步一步
 * 看一个版本怎么从"发布"走到"回收"。
 */
@RestController
public class LeaseAdminController {

    private final VersionLifecycleRegistry registry;

    public LeaseAdminController(VersionLifecycleRegistry registry) {
        this.registry = registry;
    }

    @GetMapping("/gateway/state")
    public Map<String, Object> state() {
        return Map.of("stats", registry.stats(), "versions", registry.versions());
    }

    @PostMapping("/gateway/release")
    public Map<String, Object> release(@RequestParam int version, @RequestParam long atHour) {
        registry.release(version, atHour);
        return Map.of("ok", true, "version", version, "releasedAt", atHour, "latest", registry.latest());
    }

    @PostMapping("/gateway/clock")
    public Map<String, Object> clock(@RequestParam long advanceHours) {
        registry.advanceTo(registry.clock() + advanceHours);
        return Map.of("ok", true, "clock", registry.clock());
    }

    @PostMapping("/gateway/gc")
    public Map<String, Object> gc() {
        List<Integer> reclaimed = registry.gc(registry.clock());
        return Map.of("ok", true, "clock", registry.clock(), "reclaimed", reclaimed,
                "alive", registry.stats().get("alive"));
    }
}
