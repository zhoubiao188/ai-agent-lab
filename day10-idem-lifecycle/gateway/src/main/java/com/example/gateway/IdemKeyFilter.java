package com.example.gateway;

import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * 网关上的幂等键闸门。
 *
 * <p>为什么幂等键的**校验**要放在网关:键是客户端给的,是整个系统里唯一一处
 * "外部输入直接影响存储主键"的地方。放在业务服务里校验,你有 12 个服务就要写 12 遍,
 * 而且总有一个忘了。
 *
 * <p>这里只做两件事:写操作必须带 X-Idem-Key,且长度/字符集受控。
 * 键**怎么生成、活多久**不归网关管 —— 那是业务和存储的事。
 * 边界划清之后,网关能拦住的问题就只剩一类:格式胡来的键。
 */
@Component
public class IdemKeyFilter implements GlobalFilter, Ordered {

    private static final int MAX_LEN = 120;

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        String method = exchange.getRequest().getMethod().name();
        boolean write = "POST".equals(method) || "PUT".equals(method) || "PATCH".equals(method);
        if (!write) {
            return chain.filter(exchange);
        }

        String key = exchange.getRequest().getHeaders().getFirst("X-Idem-Key");
        if (key == null || key.isBlank()) {
            exchange.getResponse().setStatusCode(HttpStatus.BAD_REQUEST);
            exchange.getResponse().getHeaders().add("X-Idem-Error", "missing-key");
            return exchange.getResponse().setComplete();
        }
        if (key.length() > MAX_LEN || key.chars().anyMatch(ch -> ch < 0x21 || ch > 0x7e)) {
            exchange.getResponse().setStatusCode(HttpStatus.BAD_REQUEST);
            exchange.getResponse().getHeaders().add("X-Idem-Error", "malformed-key");
            return exchange.getResponse().setComplete();
        }
        return chain.filter(exchange);
    }

    @Override
    public int getOrder() {
        return -100;
    }
}
