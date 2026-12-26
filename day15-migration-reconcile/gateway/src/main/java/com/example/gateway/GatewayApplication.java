package com.example.gateway;

import com.example.reconcile.handoff.HandoffRegistry;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

@SpringBootApplication
public class GatewayApplication {

    public static void main(String[] args) {
        SpringApplication.run(GatewayApplication.class, args);
    }

    @Bean
    public HandoffRegistry handoffRegistry() {
        return new HandoffRegistry();
    }
}
