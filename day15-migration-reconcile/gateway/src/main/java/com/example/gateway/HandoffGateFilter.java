package com.example.gateway;

import com.example.reconcile.handoff.HandoffRegistry;
import com.example.reconcile.handoff.HandoffRegistry.Begin;
import com.example.reconcile.handoff.HandoffRegistry.Claim;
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
 * 迁移闸门过滤器:把交班单协议落在网关上。
 *
 * <ul>
 *   <li>带 {@code X-Migrate-From} + {@code X-Tool-Version}:请求把会话搬到新版本。
 *       干净会话直接改钉并回 {@code X-Epoch};有在途操作 → 409 + {@code X-Handoff-Required}
 *       + {@code X-Handoff-Id},钉住的版本先不动。</li>
 *   <li>带 {@code X-Epoch} + {@code X-Restore-Owner}:恢复者拿交班单来认领恢复权。
 *       epoch 过期或已被别的 owner 占位 → 409 + {@code X-Fence-Error: fenced...}(C4 的栅栏)。</li>
 *   <li>普通会话请求:把当前钉住的版本与 epoch 带给上游。</li>
 * </ul>
 */
@Component
public class HandoffGateFilter implements GlobalFilter, Ordered {

    public static final String H_SESSION = "X-Session-Id";
    public static final String H_VERSION = "X-Tool-Version";
    public static final String H_MIGRATE_FROM = "X-Migrate-From";
    public static final String H_EPOCH = "X-Epoch";
    public static final String H_OWNER = "X-Restore-Owner";
    public static final String H_HANDOFF_REQUIRED = "X-Handoff-Required";
    public static final String H_HANDOFF_ID = "X-Handoff-Id";
    public static final String H_FENCE_ERROR = "X-Fence-Error";
    public static final String H_PINNED = "X-Pinned-Version";

    private final HandoffRegistry registry;

    public HandoffGateFilter(HandoffRegistry registry) {
        this.registry = registry;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpRequest req = exchange.getRequest();
        String session = req.getHeaders().getFirst(H_SESSION);
        if (session == null || session.isBlank()) {
            return chain.filter(exchange);
        }
        String versionHdr = req.getHeaders().getFirst(H_VERSION);
        String fromHdr = req.getHeaders().getFirst(H_MIGRATE_FROM);
        String epochHdr = req.getHeaders().getFirst(H_EPOCH);

        if (fromHdr != null) {
            int from;
            int to;
            try {
                from = Integer.parseInt(fromHdr.trim());
                to = Integer.parseInt(versionHdr == null ? "" : versionHdr.trim());
            } catch (NumberFormatException e) {
                return json(exchange, HttpStatus.BAD_REQUEST, "{\"error\":\"bad-version-header\"}");
            }
            Begin b = registry.beginMigration(session, from, to);
            if (b.ok()) {
                exchange.getResponse().getHeaders().set(H_EPOCH, String.valueOf(b.epoch()));
                return json(exchange, HttpStatus.OK,
                        "{\"migrated\":true,\"session\":\"" + session + "\",\"epoch\":" + b.epoch() + "}");
            }
            if (b.handoffRequired()) {
                ServerHttpResponse resp = exchange.getResponse();
                resp.getHeaders().set(H_HANDOFF_REQUIRED, "true");
                resp.getHeaders().set(H_HANDOFF_ID, b.handoffId());
                resp.getHeaders().set(H_EPOCH, String.valueOf(b.epoch()));
                return json(exchange, HttpStatus.CONFLICT,
                        "{\"error\":\"handoff-required\",\"handoffId\":\"" + b.handoffId()
                                + "\",\"epoch\":" + b.epoch() + "}");
            }
            return json(exchange, HttpStatus.valueOf(b.httpStatus()),
                    "{\"error\":\"" + b.reason() + "\"}");
        }

        if (epochHdr != null) {
            long epoch;
            int to;
            try {
                epoch = Long.parseLong(epochHdr.trim());
                to = Integer.parseInt(versionHdr == null ? "" : versionHdr.trim());
            } catch (NumberFormatException e) {
                return json(exchange, HttpStatus.BAD_REQUEST, "{\"error\":\"bad-epoch-header\"}");
            }
            String owner = req.getHeaders().getFirst(H_OWNER);
            if (owner == null || owner.isBlank()) {
                owner = "restore-worker";
            }
            Claim c = registry.claim(session, epoch, to, owner);
            if (!c.ok()) {
                exchange.getResponse().getHeaders().set(H_FENCE_ERROR, c.reason());
                return json(exchange, HttpStatus.valueOf(c.httpStatus()),
                        "{\"error\":\"" + c.reason() + "\"}");
            }
            exchange.getResponse().getHeaders().set(H_EPOCH, String.valueOf(c.epoch()));
            ServerHttpRequest mutated = req.mutate()
                    .header(H_EPOCH, String.valueOf(c.epoch()))
                    .header(H_OWNER, owner)
                    .build();
            return chain.filter(exchange.mutate().request(mutated).build());
        }

        if (registry.exists(session)) {
            HandoffRegistry.View v = registry.view(session);
            exchange.getResponse().getHeaders().set(H_PINNED, "v" + v.pinnedVersion());
            ServerHttpRequest mutated = req.mutate()
                    .header(H_PINNED, "v" + v.pinnedVersion())
                    .header(H_EPOCH, String.valueOf(v.epoch()))
                    .build();
            return chain.filter(exchange.mutate().request(mutated).build());
        }
        return chain.filter(exchange);
    }

    private Mono<Void> json(ServerWebExchange exchange, HttpStatus status, String body) {
        ServerHttpResponse resp = exchange.getResponse();
        resp.setStatusCode(status);
        resp.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        return resp.writeWith(Mono.just(resp.bufferFactory().wrap(bytes)));
    }

    @Override
    public int getOrder() {
        return -100;
    }
}
