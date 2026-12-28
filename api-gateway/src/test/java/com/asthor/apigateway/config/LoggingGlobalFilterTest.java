package com.asthor.apigateway.config;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.core.Ordered;
import org.springframework.http.HttpMethod;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.net.URI;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LoggingGlobalFilterTest {

    private LoggingGlobalFilter loggingGlobalFilter;
    private GatewayFilterChain chain;

    @BeforeEach
    void setUp() {
        loggingGlobalFilter = new LoggingGlobalFilter();
        chain = mock(GatewayFilterChain.class);
    }

    @Test
    void testFilterLogsAndChainsRequest() {
        MockServerHttpRequest request = MockServerHttpRequest
                .get("/api/v1/assets")
                .build();
        ServerWebExchange exchange = MockServerWebExchange.from(request);

        when(chain.filter(any(ServerWebExchange.class))).thenReturn(Mono.empty());

        Mono<Void> result = loggingGlobalFilter.filter(exchange, chain);

        StepVerifier.create(result)
                .verifyComplete();

        verify(chain).filter(exchange);
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void testFilterLogsOnlyTheRawPath(CapturedOutput output) {
        MockServerHttpRequest request = MockServerHttpRequest
                .method(HttpMethod.GET, URI.create(
                        "http://internal-host:8080/api/v1/incidents/a%0Ab?assignee=jane.doe"))
                .build();
        ServerWebExchange exchange = MockServerWebExchange.from(request);

        when(chain.filter(any(ServerWebExchange.class))).thenReturn(Mono.empty());

        StepVerifier.create(loggingGlobalFilter.filter(exchange, chain))
                .verifyComplete();

        assertThat(output)
                .contains("Incoming request: [GET] /api/v1/incidents/a%0Ab")
                .contains("Completed request: [GET] /api/v1/incidents/a%0Ab")
                .doesNotContain("assignee", "jane.doe", "internal-host");
    }

    @Test
    void testGetOrder() {
        assertEquals(Ordered.LOWEST_PRECEDENCE, loggingGlobalFilter.getOrder());
    }
}
