package com.example.gateway;

import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 钉版本必须在网关做,而且必须是<b>强制</b>的。
 *
 * <p>这一条不是洁癖。缓存是按前缀字节命中的:一个会话只要在两次请求之间换了工具块,
 * 上一次那几千 token 的 KV 就等于白算。而"换不换版本"如果由客户端自己决定,
 * 那么任何一个没升级的客户端、任何一个想"试试新工具"的前端开关,都能把整个
 * 缓存池打穿 —— 你省下来的钱会在别人的发版节奏里漏光。
 *
 * <p>所以网关做三件事:
 * <b>1、</b> 会话第一次出现时,把它的 {@code X-Tool-Version} 记下来,这就是它这一生的
 * 版本(钉住),之后所有请求都拿这个值往下传;
 * <b>2、</b> 客户端第二次报不同的版本,直接 409 —— 想换版本,得显式带
 * {@code X-Version-Switch: 1},那是一次"会话迁移",要单独计量;
 * <b>3、</b> 版本号超过服务端已发布的最高版本,409 —— 灰度期最容易出这种事:
 * 网关已经知道 v41 了,某个节点的配置还停在 v40。
 */
@Component
public class VersionPinFilter implements GlobalFilter, Ordered {

    private static final String SESSION_HEADER = "X-Session-Id";
    private static final String VERSION_HEADER = "X-Tool-Version";
    private static final String SWITCH_HEADER = "X-Version-Switch";
    private static final String HIGH_WATER_HEADER = "X-Max-Version";

    private static final int MAX_SESSIONS = 20_000;

    private final Map<String, Integer> pinned = new ConcurrentHashMap<>();
    private final Map<String, Integer> switches = new ConcurrentHashMap<>();
    /** 服务端已经发布出去的最高版本。灰度期最常见的 409 就是某个节点落后于它。 */
    @Value("${toolver.released-version:60}")
    private int releasedVersion;

    private volatile int highWater = -1;

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        String sessionId = exchange.getRequest().getHeaders().getFirst(SESSION_HEADER);
        String versionRaw = exchange.getRequest().getHeaders().getFirst(VERSION_HEADER);

        if (sessionId == null || sessionId.isBlank() || versionRaw == null || versionRaw.isBlank()) {
            // 没带会话/版本的请求(健康检查、文档页)照常放行,但标出来:这条链路没被保护。
            exchange.getResponse().getHeaders().add("X-Version-Pin", "off");
            return chain.filter(exchange);
        }

        int declared;
        try {
            declared = Integer.parseInt(versionRaw.trim());
        } catch (NumberFormatException e) {
            return reject(exchange, HttpStatus.BAD_REQUEST, "version-not-a-number");
        }

        if (declared > releasedVersion) {
            return reject(exchange, HttpStatus.CONFLICT, "version-not-released");
        }
        highWater = Math.max(highWater, declared);

        if (pinned.size() > MAX_SESSIONS) {
            // 生产里这里应该是 Redis + TTL:会话 TTL 到了,钉的版本才可以回收。
            pinned.clear();
            switches.clear();
        }

        boolean explicitSwitch = "1".equals(exchange.getRequest().getHeaders().getFirst(SWITCH_HEADER));
        Integer held = pinned.get(sessionId);
        if (held == null) {
            pinned.put(sessionId, declared);
            held = declared;
        } else if (held != declared) {
            if (!explicitSwitch) {
                return reject(exchange, HttpStatus.CONFLICT, "session-pinned-to-v" + held);
            }
            pinned.put(sessionId, declared);
            switches.merge(sessionId, 1, Integer::sum);
            held = declared;
        }

        int finalVersion = held;
        exchange.getResponse().getHeaders().add("X-Version-Pin", "on");
        exchange.getResponse().getHeaders().add(VERSION_HEADER, String.valueOf(finalVersion));
        exchange.getResponse().getHeaders().add("X-Version-Switches",
                String.valueOf(switches.getOrDefault(sessionId, 0)));
        return chain.filter(exchange.mutate()
                .request(r -> r.header(VERSION_HEADER, String.valueOf(finalVersion)))
                .build());
    }

    private Mono<Void> reject(ServerWebExchange exchange, HttpStatus status, String reason) {
        exchange.getResponse().setStatusCode(status);
        exchange.getResponse().getHeaders().add("X-Version-Pin", "blocked");
        exchange.getResponse().getHeaders().add("X-Version-Error", reason);
        return exchange.getResponse().setComplete();
    }

    @Override
    public int getOrder() {
        return -100;
    }
}
