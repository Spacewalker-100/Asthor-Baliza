package com.asthor.apigateway.config;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * While there is no login, any web page open in the user's browser can reach the local API. This filter
 * rejects unknown {@code Host} names (DNS rebinding) and writes sent by other sites, which browsers deliver
 * without a preflight when the request is "simple". It applies to every path, actuator included.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
class RequestOriginWebFilter implements WebFilter {

    private static final Set<HttpMethod> SAFE_METHODS = Set.of(HttpMethod.GET, HttpMethod.HEAD, HttpMethod.OPTIONS);
    private static final Pattern HOST_AND_PORT = Pattern.compile("(\\[[^\\]]+]|[^:]+)(?::\\d{1,5})?");

    private final Set<String> allowedHosts;
    private final Set<String> allowedOrigins;
    private final ProblemResponseWriter problems;

    RequestOriginWebFilter(GatewaySecurityProperties properties, ProblemResponseWriter problems) {
        this.allowedHosts = lowerCase(properties.allowedHosts());
        this.allowedOrigins = lowerCase(properties.allowedOrigins());
        this.problems = problems;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        HttpHeaders headers = exchange.getRequest().getHeaders();
        if (!isKnownHost(headers.getOrEmpty(HttpHeaders.HOST))) {
            return problems.write(exchange, HttpStatus.FORBIDDEN, "INVALID_HOST", "Host is not allowed");
        }
        if (!SAFE_METHODS.contains(exchange.getRequest().getMethod()) && !isAllowedSource(headers)) {
            return problems.write(exchange, HttpStatus.FORBIDDEN, "FORBIDDEN_ORIGIN", "Origin is not allowed");
        }
        return chain.filter(exchange);
    }

    private boolean isKnownHost(List<String> values) {
        if (values.size() != 1) {
            return false;
        }
        Matcher matcher = HOST_AND_PORT.matcher(values.getFirst());
        return matcher.matches() && allowedHosts.contains(matcher.group(1).toLowerCase(Locale.ROOT));
    }

    // Clients other than browsers, such as curl, send neither header.
    private boolean isAllowedSource(HttpHeaders headers) {
        List<String> origins = headers.getOrEmpty(HttpHeaders.ORIGIN);
        if (origins.isEmpty()) {
            return !"cross-site".equalsIgnoreCase(headers.getFirst("Sec-Fetch-Site"));
        }
        // "null" is what sandboxed frames and local files send: never accepted, even if configured.
        String origin = origins.getFirst().toLowerCase(Locale.ROOT);
        return origins.size() == 1 && !"null".equals(origin) && allowedOrigins.contains(origin);
    }

    private static Set<String> lowerCase(List<String> values) {
        return values.stream().map(value -> value.toLowerCase(Locale.ROOT)).collect(Collectors.toUnmodifiableSet());
    }
}
