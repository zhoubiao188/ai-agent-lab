package com.example.gateway;

import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * 把"幂等键必须由调用方提供"这件事挡在网关。
 *
 * <p>网关最容易犯的错,是看到请求没带键就**顺手补一个 UUID**。
 * 这样补出来的键每经过一次重试都是新的,服务端看起来永远是一次全新请求 ——
 * 相当于把幂等层整个关掉,而且关得悄无声息。
 *
 * <p>正确的做法是:没有键就 400,让调用方为"这一次业务意图"生成键,
 * 并且在整个重试链路里复用同一个。
 */
@Component
public class IdempotencyKeyFilter implements GlobalFilter, Ordered {

    public static final String HEADER = "X-Idempotency-Key";

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        if (!HttpMethod.POST.equals(exchange.getRequest().getMethod())) {
            return chain.filter(exchange);
        }
        String key = exchange.getRequest().getHeaders().getFirst(HEADER);
        if (key == null || key.isBlank()) {
            exchange.getResponse().setStatusCode(HttpStatus.BAD_REQUEST);
            exchange.getResponse().getHeaders().add("X-Idem-Reject", "missing-key");
            return exchange.getResponse().setComplete();
        }
        // 键本身不做任何加工,原样透传。网关不该"帮忙"改写它。
        return chain.filter(exchange);
    }

    @Override
    public int getOrder() {
        return -100;
    }
}
