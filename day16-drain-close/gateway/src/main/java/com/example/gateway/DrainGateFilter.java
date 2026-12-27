package com.example.gateway;

import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;

/**
 * 排空闸门:按请求头 X-Tool-Version 把「已经封口 / 已经关闭 / 墓碑已删」三个状态落到 HTTP 上。
 *
 * <ul>
 *   <li>OPEN:原样放行</li>
 *   <li>SEALED:带 X-Legacy: true 的排空流量放行;不带的一律 410(封口后不收新单)</li>
 *   <li>CLOSED:墓碑还在。带 X-Callback: true 的迟到回调 200 收下并转对账;其余 410(带 tombstone 信息)</li>
 *   <li>PURGED:墓碑已删,只剩 404</li>
 * </ul>
 */
@Component
public class DrainGateFilter implements GlobalFilter, Ordered {

    private static final String H_VERSION = "X-Tool-Version";
    private final DrainRegistry registry;

    public DrainGateFilter(DrainRegistry registry) {
        this.registry = registry;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpRequest req = exchange.getRequest();
        String raw = req.getHeaders().getFirst(H_VERSION);
        if (raw == null) {
            return chain.filter(exchange);
        }
        int version;
        try {
            version = Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            return chain.filter(exchange);
        }
        DrainRegistry.State state = registry.stateOf(version);
        if (state == null || state == DrainRegistry.State.OPEN) {
            return chain.filter(exchange);
        }
        ServerHttpResponse res = exchange.getResponse();
        HttpHeaders h = res.getHeaders();
        h.add("X-Drain-State", state.name());
        h.add("X-Drain-Version", String.valueOf(version));

        boolean legacy = "true".equalsIgnoreCase(req.getHeaders().getFirst("X-Legacy"));
        boolean callback = "true".equalsIgnoreCase(req.getHeaders().getFirst("X-Callback"));

        switch (state) {
            case SEALED -> {
                if (legacy) {
                    h.add("X-Drain-Decision", "legacy-accepted");
                    return chain.filter(exchange);
                }
                h.add("X-Drain-Decision", "rejected-new-call");
                return json(res, HttpStatus.GONE, "{\"error\":\"sealed\",\"version\":" + version
                        + ",\"message\":\"v" + version + " 已封口:不再收新调用,只排空存量;请升级到当前版本\"}");
            }
            case CLOSED -> {
                if (callback) {
                    h.add("X-Drain-Decision", "tombstone-callback");
                    h.add("X-Tombstone", "v" + version);
                    return json(res, HttpStatus.OK, "{\"tombstone\":\"v" + version
                            + "\",\"accepted\":true,\"route\":\"reconcile-ledger\",\"message\":\"墓碑收下迟到回调,转对账账本按幂等键销账\"}");
                }
                h.add("X-Drain-Decision", "tombstone-gone");
                h.add("X-Tombstone", "v" + version);
                return json(res, HttpStatus.GONE, "{\"error\":\"closed\",\"version\":" + version
                        + ",\"tombstone\":true,\"message\":\"v" + version + " 排空通道已关闭:墓碑仍在,带回调标记由墓碑转对账\"}");
            }
            case PURGED -> {
                h.add("X-Drain-Decision", "no-tombstone");
                h.add("X-Tombstone", "none");
                return json(res, HttpStatus.NOT_FOUND, "{\"error\":\"version-purged\",\"version\":" + version
                        + ",\"tombstone\":false,\"message\":\"v" + version + " 墓碑已删:这条迟到的消息没人认得\"}");
            }
            default -> {
                return chain.filter(exchange);
            }
        }
    }

    private Mono<Void> json(ServerHttpResponse res, HttpStatus status, String body) {
        res.setStatusCode(status);
        res.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        return res.writeWith(Mono.just(res.bufferFactory().wrap(bytes)));
    }

    @Override
    public int getOrder() {
        return -100;
    }
}
