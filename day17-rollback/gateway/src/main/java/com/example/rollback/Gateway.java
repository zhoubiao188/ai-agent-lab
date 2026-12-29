package com.example.rollback;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.cloud.gateway.route.builder.RouteLocatorBuilder;
import org.springframework.context.annotation.Bean;

@SpringBootApplication
public class Gateway {
    public static void main(String[] args) {
        SpringApplication.run(Gateway.class, args);
    }

    @Bean
    RouteLocator rollbackRoutes(RouteLocatorBuilder routes, @Value("${agent.uri}") String uri) {
        return routes.routes()
                .route("rollback", route -> route.path("/api/**").uri(uri))
                .build();
    }
}
