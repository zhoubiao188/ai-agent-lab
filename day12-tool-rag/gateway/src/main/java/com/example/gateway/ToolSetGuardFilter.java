package com.example.gateway;

import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 工具集闸门。
 *
 * <p>为什么这件事必须在网关做:工具块的变化率是一个<b>跨服务的、全局的</b>指标。
 * 放在 agent 服务里,只能看到自己这一路的抖动;放在网关,才能看到"同一个会话
 * 在 4 轮里换了 4 次工具集"这种把缓存彻底废掉的行为,并且当场拒掉。
 *
 * <p>两条规则:
 * <b>1、</b> 工具块超过 40k token 直接拒 —— 那基本是把整份目录塞进来了,
 * 而且没有哪个模型能在那样的干扰项里选对工具;
 * <b>2、</b> 同一个会话里工具集指纹变化超过 2 次,拒。变更是要付费的,
 * 免费的东西没人会省着用。
 */
@Component
public class ToolSetGuardFilter implements GlobalFilter, Ordered {

    private static final String KEY_HEADER = "X-Tool-Set-Key";
    private static final String SESSION_HEADER = "X-Session-Id";
    private static final String TOKENS_HEADER = "X-Tool-Set-Tokens";
    private static final String CHANGES_HEADER = "X-Tool-Set-Changes";

    private static final int MAX_TOOL_TOKENS = 40_000;
    private static final int MAX_CHANGES_PER_SESSION = 2;
    private static final int MAX_SESSIONS = 4096;

    private final Map<String, State> states = new ConcurrentHashMap<>();

    private static final class State {
        private String key;
        private int changes;

        State(String key) {
            this.key = key;
        }
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        String key = exchange.getRequest().getHeaders().getFirst(KEY_HEADER);
        String tokensRaw = exchange.getRequest().getHeaders().getFirst(TOKENS_HEADER);
        if (key == null || key.isBlank()) {
            // 没带指纹的请求照常放行,但要标出来:这条链路没被保护。
            exchange.getResponse().getHeaders().add("X-Tool-Set-Guard", "off");
            return chain.filter(exchange);
        }

        int tokens = 0;
        if (tokensRaw != null && !tokensRaw.isBlank()) {
            try {
                tokens = Integer.parseInt(tokensRaw.trim());
            } catch (NumberFormatException e) {
                return reject(exchange, "tool-tokens-not-a-number");
            }
        }
        if (tokens > MAX_TOOL_TOKENS) {
            return reject(exchange, "tool-set-too-large");
        }

        String sessionId = exchange.getRequest().getHeaders().getFirst(SESSION_HEADER);
        if (sessionId == null || sessionId.isBlank()) {
            sessionId = key;
        }
        if (states.size() > MAX_SESSIONS) {
            states.clear();
        }
        State state = states.computeIfAbsent(sessionId, State::new);
        int changes;
        synchronized (state) {
            if (!key.equals(state.key)) {
                state.key = key;
                state.changes++;
            }
            changes = state.changes;
        }
        if (changes > MAX_CHANGES_PER_SESSION) {
            return reject(exchange, "tool-set-churn");
        }

        exchange.getResponse().getHeaders().add(CHANGES_HEADER, String.valueOf(changes));
        exchange.getResponse().getHeaders().add("X-Tool-Set-Guard", "on");
        int finalChanges = changes;
        return chain.filter(exchange.mutate()
                .request(r -> r.header(CHANGES_HEADER, String.valueOf(finalChanges)))
                .build());
    }

    private Mono<Void> reject(ServerWebExchange exchange, String reason) {
        exchange.getResponse().setStatusCode(HttpStatus.TOO_MANY_REQUESTS);
        exchange.getResponse().getHeaders().add("X-Tool-Set-Error", reason);
        return exchange.getResponse().setComplete();
    }

    @Override
    public int getOrder() {
        return -100;
    }
}
