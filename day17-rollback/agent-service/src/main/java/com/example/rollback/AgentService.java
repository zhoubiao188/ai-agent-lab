package com.example.rollback;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@SpringBootApplication
@RestController
public class AgentService {
    public static void main(String[] args) {
        SpringApplication.run(AgentService.class, args);
    }

    @GetMapping("/api/preview")
    public Rollback.Report preview(@RequestParam(defaultValue = "10") int minute) {
        try {
            return Rollback.preview(minute);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }

    @GetMapping("/api/replay")
    public Handoff.Outcome replay(@RequestParam Handoff.Writer first) {
        return Handoff.replay(first);
    }
}
