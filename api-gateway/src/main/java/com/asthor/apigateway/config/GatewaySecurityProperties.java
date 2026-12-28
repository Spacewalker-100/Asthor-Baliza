package com.asthor.apigateway.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.unit.DataSize;

import java.util.List;

/**
 * Protection of the gateway while there is no login.
 *
 * @param allowedOrigins browser origins allowed to write, as sent in {@code Origin} (scheme://host[:port])
 * @param allowedHosts   names accepted in the {@code Host} header, without port
 * @param maxRequestSize largest accepted request body
 */
@ConfigurationProperties("asthor.security")
public record GatewaySecurityProperties(
        @DefaultValue List<String> allowedOrigins,
        @DefaultValue({"127.0.0.1", "localhost"}) List<String> allowedHosts,
        @DefaultValue("64KB") DataSize maxRequestSize) {
}
