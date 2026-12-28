package com.asthor.coreservice;

import jakarta.persistence.EntityManagerFactory;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Import(PostgresTestConfiguration.class)
class CoreServiceApplicationIT {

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
