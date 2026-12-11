package com.example.gateway;

import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * 网关上的「上下文预算」闸门。
 *
 * <p>为什么预算要在网关定?因为它是<b>客户端能直接影响账单</b>的唯一一个数字。
 * 放在业务代码里,12 个服务会写 12 个默认值,其中一个写 100000,月末账单里没人认得出来。
 *
 * <p>这里做三件事,而且只做这三件:
 * <b>1、</b> 缺省补 2800(与前端同一个默认值);
 * <b>2、</b> 超出有效注意力窗口的请求直接拒(不是截断 —— 截断会让调用方以为自己拿到了全部上下文);
 * <b>3、</b> 把最终生效值写回响应头,让调用方和账单能对上账。
 */
@Component
public class ContextBudgetFilter implements GlobalFilter, Ordered {

    private static final String HEADER = "X-Context-Budget";
    private static final String EFFECTIVE = "X-Context-Budget-Effective";
    private static final int DEFAULT_BUDGET = 2_800;
    /** 取大模型有效注意力窗口的上界。超过它,多塞的 token 只会拉低准确率。 */
    private static final int CEILING = 9_000;
    private static final int FLOOR = 200;

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        String raw = exchange.getRequest().getHeaders().getFirst(HEADER);
        int budget = DEFAULT_BUDGET;
        if (raw != null && !raw.isBlank()) {
            try {
                budget = Integer.parseInt(raw.trim());
            } catch (NumberFormatException e) {
                return reject(exchange, "budget-not-a-number");
            }
        }
        if (budget < FLOOR) {
            return reject(exchange, "budget-below-floor");
        }
        if (budget > CEILING) {
            // 不是简单截断:调用方必须知道自己的预算被改变了,否则它会以为上下文是完整的
            return reject(exchange, "budget-above-attention-window");
        }

        int effective = budget;
        exchange.getResponse().getHeaders().add(EFFECTIVE, String.valueOf(effective));
        return chain.filter(exchange.mutate()
                .request(r -> r.header(EFFECTIVE, String.valueOf(effective)))
                .build());
    }

    private Mono<Void> reject(ServerWebExchange exchange, String reason) {
        exchange.getResponse().setStatusCode(HttpStatus.BAD_REQUEST);
        exchange.getResponse().getHeaders().add("X-Context-Budget-Error", reason);
        return exchange.getResponse().setComplete();
    }

    @Override
    public int getOrder() {
        return -90;
    }
}
