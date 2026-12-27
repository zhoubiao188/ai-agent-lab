package com.example.gateway;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** 演示用管理口:造版本槽位、封口、改未结清数、关闭、删墓碑。 */
@RestController
@RequestMapping("/gateway/versions")
public class DrainAdminController {

    private final DrainRegistry registry;

    public DrainAdminController(DrainRegistry registry) {
        this.registry = registry;
    }

    @PostMapping
    public DrainRegistry.View register(@RequestParam int version,
                                       @RequestParam(defaultValue = "0") int unsettled) {
        return registry.register(version, unsettled);
    }

    @GetMapping("/{version}")
    public ResponseEntity<?> view(@PathVariable int version) {
        DrainRegistry.View v = registry.view(version);
        return v == null ? ResponseEntity.status(404).body(Map.of("error", "version-unknown")) : ResponseEntity.ok(v);
    }

    @PostMapping("/{version}/seal")
    public ResponseEntity<?> seal(@PathVariable int version) {
        return toResponse(registry.seal(version));
    }

    @PostMapping("/{version}/unsettled")
    public ResponseEntity<?> unsettled(@PathVariable int version, @RequestParam int n) {
        return toResponse(registry.setUnsettled(version, n));
    }

    @PostMapping("/{version}/close")
    public ResponseEntity<?> close(@PathVariable int version,
                                   @RequestParam(defaultValue = "false") boolean force) {
        return toResponse(registry.close(version, force));
    }

    @PostMapping("/{version}/purge")
    public ResponseEntity<?> purge(@PathVariable int version) {
        return toResponse(registry.purge(version));
    }

    private ResponseEntity<?> toResponse(DrainRegistry.Result r) {
        if (r.ok()) {
            return ResponseEntity.ok(r.view());
        }
        if (r.view() == null) {
            return ResponseEntity.status(r.status()).body(Map.of("error", r.error()));
        }
        return ResponseEntity.status(r.status()).body(Map.of("error", r.error(), "slot", r.view()));
    }
}
