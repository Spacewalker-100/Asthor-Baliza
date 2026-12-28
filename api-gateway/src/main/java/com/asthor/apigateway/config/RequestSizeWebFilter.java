package com.asthor.apigateway.config;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.core.io.buffer.DataBufferLimitException;
import org.springframework.core.io.buffer.DataBufferUtils;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpRequestDecorator;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/**
 * Limits request bodies. Spring Cloud Gateway's {@code RequestSize} only reads {@code Content-Length}, which
 * chunked requests do not send, so the body is read here, up to the limit, before anything reaches the core.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
class RequestSizeWebFilter implements WebFilter {

    private final int maxBytes;
    private final ProblemResponseWriter problems;

    RequestSizeWebFilter(GatewaySecurityProperties properties, ProblemResponseWriter problems) {
        this.maxBytes = Math.toIntExact(properties.maxRequestSize().toBytes());
        this.problems = problems;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        if (exchange.getRequest().getHeaders().getContentLength() > maxBytes) {
            return reject(exchange);
        }
        return DataBufferUtils.join(exchange.getRequest().getBody(), maxBytes)
                .map(buffer -> withBody(exchange, buffer))
                .defaultIfEmpty(exchange)
                .onErrorResume(DataBufferLimitException.class, ex -> reject(exchange).then(Mono.empty()))
                .flatMap(chain::filter);
    }

    private Mono<Void> reject(ServerWebExchange exchange) {
        return problems.write(exchange, HttpStatus.CONTENT_TOO_LARGE, "PAYLOAD_TOO_LARGE",
                "Request body is too large");
    }

    private static ServerWebExchange withBody(ServerWebExchange exchange, DataBuffer buffer) {
        byte[] body = new byte[buffer.readableByteCount()];
        buffer.read(body);
        DataBufferUtils.release(buffer);
        ServerHttpRequest request = new ServerHttpRequestDecorator(exchange.getRequest()) {
            @Override
            public Flux<DataBuffer> getBody() {
                return Flux.defer(() -> Flux.just(exchange.getResponse().bufferFactory().wrap(body)));
            }
        };
        return exchange.mutate().request(request).build();
    }
}
