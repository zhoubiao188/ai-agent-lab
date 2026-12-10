package com.example.agent;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 演示服务。前端只有一个目的:让你**亲手把时钟推过 24 小时**,
 * 然后看着重试从"重放"变成"又扣了一笔"。
 *
 * <p>光看表格不会记住这件事,手动拖一下时间轴会。
 */
@SpringBootApplication
@EnableScheduling
public class LifecycleApplication {

    public static void main(String[] args) {
        SpringApplication.run(LifecycleApplication.class, args);
    }
}
