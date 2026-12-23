package com.example.gateway;

import com.example.lifecycle.registry.VersionLifecycleRegistry;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

@SpringBootApplication
public class GatewayApplication {

    public static void main(String[] args) {
        SpringApplication.run(GatewayApplication.class, args);
    }

    /**
     * 网关侧唯一的状态:版本登记表。所有准入判断、回收判断都在这一个对象里,
     * 所以它天然是"单点真相"—— 演示里用虚拟时钟驱动它。
     */
    @Bean
    public VersionLifecycleRegistry versionRegistry(
            @Value("${lifecycle.grace-hours:24}") int graceHours,
            @Value("${lifecycle.rollback-hours:24}") int rollbackHours,
            @Value("${lifecycle.lease-hours:24}") int leaseHours,
            @Value("${lifecycle.initial-version:1}") int initialVersion) {
        VersionLifecycleRegistry registry = new VersionLifecycleRegistry(graceHours, rollbackHours, leaseHours, 0);
        registry.release(initialVersion, 0);
        return registry;
    }
}
