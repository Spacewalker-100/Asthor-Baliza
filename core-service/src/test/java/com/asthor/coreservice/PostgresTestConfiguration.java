package com.asthor.coreservice;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * PostgreSQL shared by the {@code *IT} classes: they reuse one cached Spring context, and therefore one
 * container, which Spring stops when the context closes. Without Docker these classes fail, never skip.
 */
@TestConfiguration(proxyBeanMethods = false)
public class PostgresTestConfiguration {

    // Same major version as Supabase (supabase/config.jsonc).
    @Bean
    @ServiceConnection
    PostgreSQLContainer postgres() {
        return new PostgreSQLContainer("postgres:17");
    }
}
