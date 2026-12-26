package com.example.gateway;

import com.example.reconcile.handoff.HandoffRegistry;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 演示用管理口:造会话槽位、改在途数、释放恢复权。 */
@RestController
@RequestMapping("/gateway/sessions")
public class HandoffAdminController {

    private final HandoffRegistry registry;

    public HandoffAdminController(HandoffRegistry registry) {
        this.registry = registry;
    }

    @PostMapping
    public HandoffRegistry.View register(@RequestParam String session,
                                         @RequestParam(defaultValue = "1") int version,
                                         @RequestParam(defaultValue = "0") int pending) {
        registry.register(session, version, pending);
        return registry.view(session);
    }

    @GetMapping("/{session}")
    public HandoffRegistry.View view(@PathVariable String session) {
        return registry.view(session);
    }

    @PostMapping("/{session}/pending")
    public HandoffRegistry.View setPending(@PathVariable String session, @RequestParam int n) {
        registry.setPending(session, n);
        return registry.view(session);
    }

    @PostMapping("/{session}/complete")
    public HandoffRegistry.Claim complete(@PathVariable String session, @RequestParam String owner) {
        return registry.complete(session, owner);
    }
}
