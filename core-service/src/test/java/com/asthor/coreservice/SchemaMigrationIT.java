package com.asthor.coreservice;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.OffsetDateTime;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Import(PostgresTestConfiguration.class)
class SchemaMigrationIT {

    @Autowired
    private PostgreSQLContainer postgres;

    @Autowired
    private JdbcTemplate jdbc;

    // Each case migrates its own schema, so the application schema is not touched.
    @ParameterizedTest
    @CsvSource({"upgrade_santiago, America/Santiago", "upgrade_tokyo, Asia/Tokyo"})
    void v2KeepsExistingRowsAsUtcWhateverTheSessionTimeZone(String schema, String timeZone) {
        flyway(schema, timeZone, "1").migrate();
        jdbc.update("INSERT INTO " + schema + ".assets (name, type, status, created_at) "
                + "VALUES ('old asset', 'SERVER', 'ACTIVE', TIMESTAMP '2026-07-15 10:30:00.123456')");
        jdbc.update("INSERT INTO " + schema + ".incidents (title, severity, status, created_at, sla_due_date) "
                + "VALUES ('with due date', 'HIGH', 'OPEN', TIMESTAMP '2026-01-15 23:45:00', "
                + "TIMESTAMP '2026-01-16 07:45:00')");
        jdbc.update("INSERT INTO " + schema + ".incidents (title, severity, status, created_at) "
                + "VALUES ('without due date', 'LOW', 'CLOSED', TIMESTAMP '2026-04-05 00:30:00')");

        assertThat(flyway(schema, timeZone, "2").migrate().migrationsExecuted).isEqualTo(1);

        Map<String, Object> asset = jdbc.queryForMap("SELECT * FROM " + schema + ".assets");
        assertInstant(schema, "assets", "created_at", "old asset", "2026-07-15T10:30:00.123456Z");
        assertThat(asset.get("updated_at")).isEqualTo(asset.get("created_at"));

        assertInstant(schema, "incidents", "created_at", "with due date", "2026-01-15T23:45:00Z");
        assertInstant(schema, "incidents", "sla_due_date", "with due date", "2026-01-16T07:45:00Z");
        assertInstant(schema, "incidents", "created_at", "without due date", "2026-04-05T00:30:00Z");
        assertThat(jdbc.queryForList("SELECT * FROM " + schema + ".incidents"))
                .hasSize(2)
                .allSatisfy(row -> {
                    assertThat(row.get("updated_at")).isEqualTo(row.get("created_at"));
                    assertThat(row.get("version")).isEqualTo(0L);
                    assertThat(row.get("assignee")).isNull();
                    assertThat(row.get("resolved_at")).isNull();
                    assertThat(row.get("closed_at")).isNull();
                });
        assertThat(jdbc.queryForObject("SELECT count(*) FROM " + schema + ".incidents "
                + "WHERE title = 'without due date' AND sla_due_date IS NULL", Integer.class)).isOne();
    }

    @Test
    void v2ColumnsHaveTheExpectedTypesAndConstraints() {
        assertThat(jdbc.queryForList("""
                SELECT table_name || '.' || column_name || ' ' || data_type
                       || coalesce('(' || character_maximum_length || ')', '')
                       || CASE is_nullable WHEN 'NO' THEN ' not null' ELSE '' END
                       || coalesce(' default ' || column_default, '')
                FROM information_schema.columns
                WHERE table_schema = 'asthor' AND table_name IN ('assets', 'incidents')
                  AND column_name IN ('created_at', 'updated_at', 'sla_due_date', 'assignee',
                                      'resolved_at', 'closed_at', 'version')
                """, String.class))
                .containsExactlyInAnyOrder(
                        "assets.created_at timestamp with time zone not null",
                        "assets.updated_at timestamp with time zone not null",
                        "incidents.created_at timestamp with time zone not null",
                        "incidents.updated_at timestamp with time zone not null",
                        "incidents.sla_due_date timestamp with time zone",
                        "incidents.assignee character varying(100)",
                        "incidents.resolved_at timestamp with time zone",
                        "incidents.closed_at timestamp with time zone",
                        "incidents.version bigint not null default 0");

        assertThat(jdbc.queryForList("""
                SELECT conname FROM pg_constraint
                WHERE connamespace = 'asthor'::regnamespace AND contype IN ('c', 'f')
                """, String.class))
                .contains("fk_incidents_asset", "ck_assets_type", "ck_assets_status",
                        "ck_incidents_severity", "ck_incidents_status");
    }

    @Test
    void v2CreatesTheIncidentIndexes() {
        assertThat(jdbc.queryForList("""
                SELECT indexdef FROM pg_indexes
                WHERE schemaname = 'asthor' AND tablename = 'incidents' AND indexname LIKE 'idx\\_%'
                """, String.class))
                .containsExactlyInAnyOrder(
                        "CREATE INDEX idx_incidents_created_at_id ON asthor.incidents "
                                + "USING btree (created_at DESC, id DESC)",
                        "CREATE INDEX idx_incidents_status_created_at ON asthor.incidents "
                                + "USING btree (status, created_at DESC)",
                        "CREATE INDEX idx_incidents_asset_id ON asthor.incidents USING btree (asset_id)");
    }

    private Flyway flyway(String schema, String timeZone, String target) {
        // The JDBC driver sets the session time zone from the JVM, so override it on every connection.
        DriverManagerDataSource dataSource = new DriverManagerDataSource(
                postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword()) {
            @Override
            public Connection getConnection() throws SQLException {
                Connection connection = super.getConnection();
                try (Statement statement = connection.createStatement()) {
                    statement.execute("SET TIME ZONE '" + timeZone + "'");
                }
                return connection;
            }
        };
        return Flyway.configure()
                .dataSource(dataSource)
                .defaultSchema(schema)
                .target(target)
                .load();
    }

    private void assertInstant(String schema, String table, String column, String name, String expected) {
        String nameColumn = table.equals("assets") ? "name" : "title";
        OffsetDateTime actual = jdbc.queryForObject(
                "SELECT " + column + " FROM " + schema + "." + table + " WHERE " + nameColumn + " = ?",
                OffsetDateTime.class, name);
        assertThat(actual.toInstant()).isEqualTo(expected);
    }
}
