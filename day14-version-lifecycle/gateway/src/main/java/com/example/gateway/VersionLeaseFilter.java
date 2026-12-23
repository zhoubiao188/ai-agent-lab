package com.example.gateway;

import com.example.lifecycle.registry.VersionLifecycleRegistry;
import com.example.lifecycle.registry.VersionLifecycleRegistry.Decision;
import com.example.lifecycle.registry.VersionLifecycleRegistry.Status;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;

/**
 * 版本准入过滤器(对应 Day 13 的钉版本过滤器,但多了两件事:租约与回收)。
 *
 * <p>带着 {@code X-Session-Id} + {@code X-Tool-Version} 的请求:
 * <ul>
 *   <li>第一次见这个会话:钉在它声明的版本上,发一张 {@code leaseHours} 小时的租约;</li>
 *   <li>之后只认这个版本,报别的版本 → 409(要换版本得显式迁移);</li>
 *   <li>版本已经被回收 → 410 + {@code X-Migrate-To: v最新版}(不是 500);</li>
 *   <li>放行时把 {@code X-Version-Lease} 与 {@code X-Version-Pin} 带给上游。</li>
 * </ul>
 *
 * <p>两个头都不带的请求(比如控制台读 /api/ladder 的 GET)直接放行 —— 它们不是会话请求。
 */
@Component
public class VersionLeaseFilter implements GlobalFilter, Ordered {

    public static final String H_SESSION = "X-Session-Id";
    public static final String H_VERSION = "X-Tool-Version";
    public static final String H_LEASE = "X-Version-Lease";
    public static final String H_PIN = "X-Version-Pin";
    public static final String H_ERROR = "X-Version-Error";
    public static final String H_MIGRATE = "X-Migrate-To";

    private final VersionLifecycleRegistry registry;

    public VersionLeaseFilter(VersionLifecycleRegistry registry) {
        this.registry = registry;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpRequest req = exchange.getRequest();
        String session = req.getHeaders().getFirst(H_SESSION);
        String ver = req.getHeaders().getFirst(H_VERSION);
        if (session == null || session.isBlank()) {
            return chain.filter(exchange);
        }
        if (ver == null || ver.isBlank()) {
            return reject(exchange, HttpStatus.BAD_REQUEST, "missing-tool-version", null);
        }
        int declared;
        try {
            declared = Integer.parseInt(ver.trim());
        } catch (NumberFormatException e) {
            return reject(exchange, HttpStatus.BAD_REQUEST, "bad-tool-version", null);
        }

        Decision d = registry.admit(session, declared, registry.clock());
        if (!d.ok()) {
            HttpStatus status = d.status() == Status.RECLAIMED ? HttpStatus.GONE : HttpStatus.CONFLICT;
            String migrateTo = d.status() == Status.RECLAIMED ? "v" + registry.latest() : null;
            return reject(exchange, status, d.message(), migrateTo);
        }
        // 上游需要知道这张租约什么时候到期;客户端也需要在响应里看到自己的 pin 与租约
        exchange.getResponse().getHeaders().set(H_LEASE, String.valueOf(d.leaseExpireAt()));
        exchange.getResponse().getHeaders().set(H_PIN, "v" + d.pinnedVersion());
        ServerHttpRequest mutated = req.mutate()
                .header(H_LEASE, String.valueOf(d.leaseExpireAt()))
                .header(H_PIN, "v" + d.pinnedVersion())
                .build();
        return chain.filter(exchange.mutate().request(mutated).build());
    }

    private Mono<Void> reject(ServerWebExchange exchange, HttpStatus status, String error, String migrateTo) {
        ServerHttpResponse resp = exchange.getResponse();
        resp.setStatusCode(status);
        resp.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        resp.getHeaders().set(H_ERROR, error);
        if (migrateTo != null) {
            resp.getHeaders().set(H_MIGRATE, migrateTo);
        }
        String body = "{\"ok\":false,\"error\":\"" + error + "\""
                + (migrateTo != null ? ",\"migrateTo\":\"" + migrateTo + "\"" : "") + "}";
        DataBuffer buf = resp.bufferFactory().wrap(body.getBytes(StandardCharsets.UTF_8));
        return resp.writeWith(Mono.just(buf));
    }

    @Override
    public int getOrder() {
        return -100;
    }
}
