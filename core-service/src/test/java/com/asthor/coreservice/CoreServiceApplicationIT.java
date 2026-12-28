package com.asthor.coreservice;

import jakarta.persistence.EntityManagerFactory;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.assertj.core.api.Assertions.assertThat;

// Without Docker this class must fail, not be skipped: do not set disabledWithoutDocker.
@SpringBootTest
@Testcontainers
class CoreServiceApplicationIT {

    // Same major version as Supabase (supabase/config.jsonc).
    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17");

    @Autowired
    private Flyway flyway;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @Test
    void flywayAppliesV1InAsthorSchema() {
        assertThat(flyway.getConfiguration().getDefaultSchema()).isEqualTo("asthor");
        // Flyway also records the schema creation, which has no version.
        assertThat(flyway.info().applied())
                .filteredOn(migration -> migration.getVersion() != null)
                .anySatisfy(migration -> {
                    assertThat(migration.getVersion().getVersion()).isEqualTo("1");
                    assertThat(migration.getState().isFailed()).isFalse();
                });
    }

    // A schema mismatch would already stop the context; this guards that validation stays enabled.
    @Test
    void hibernateValidatesAsthorSchema() {
        assertThat(entityManagerFactory.getProperties())
                .containsEntry("hibernate.hbm2ddl.auto", "validate")
                .containsEntry("hibernate.default_schema", "asthor");
    }
}
