package com.asthor.coreservice;

import com.asthor.coreservice.domain.entity.Asset;
import com.asthor.coreservice.domain.entity.Incident;
import com.asthor.coreservice.domain.enums.AssetStatus;
import com.asthor.coreservice.domain.enums.AssetType;
import com.asthor.coreservice.domain.enums.IncidentSeverity;
import com.asthor.coreservice.domain.enums.IncidentStatus;
import com.asthor.coreservice.repository.AssetRepository;
import com.asthor.coreservice.repository.IncidentRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.TimeZone;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// Not @Transactional on purpose: every repository call commits and the next one reads from PostgreSQL.
@SpringBootTest
@Import(PostgresTestConfiguration.class)
class EntityPersistenceIT {

    @Autowired
    private AssetRepository assetRepository;

    @Autowired
    private IncidentRepository incidentRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void instantsAreStoredAndReadBackWithoutOffset() {
        Instant dueDate = Instant.parse("2026-07-15T10:30:00.123456Z");
        TimeZone original = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("America/Santiago"));
        try {
            Instant before = Instant.now().truncatedTo(ChronoUnit.MICROS);
            Incident incident = newIncident();
            incident.setSlaDueDate(dueDate);
            incident.setResolvedAt(dueDate.plusSeconds(1));
            incident.setClosedAt(dueDate.plusSeconds(2));
            Long id = incidentRepository.save(incident).getId();
            Instant after = Instant.now();

            Incident reloaded = incidentRepository.findById(id).orElseThrow();
            assertThat(reloaded.getSlaDueDate()).isEqualTo(dueDate);
            assertThat(reloaded.getResolvedAt()).isEqualTo(dueDate.plusSeconds(1));
            assertThat(reloaded.getClosedAt()).isEqualTo(dueDate.plusSeconds(2));
            assertThat(reloaded.getCreatedAt()).isBetween(before, after);
            assertThat(reloaded.getUpdatedAt()).isBetween(before, after);
            assertThat(reloaded.getVersion()).isZero();
            assertThat(jdbc.queryForObject("SELECT sla_due_date FROM asthor.incidents WHERE id = ?",
                    OffsetDateTime.class, id).toInstant()).isEqualTo(dueDate);
        } finally {
            TimeZone.setDefault(original);
        }
    }

    @Test
    void updatingAnAssetAdvancesUpdatedAtAndKeepsCreatedAt() {
        Long id = assetRepository.save(Asset.builder()
                .name("Server")
                .type(AssetType.SERVER)
                .status(AssetStatus.ACTIVE)
                .build()).getId();
        Asset created = assetRepository.findById(id).orElseThrow();
        Instant createdAt = created.getCreatedAt();
        Instant firstUpdatedAt = created.getUpdatedAt();

        created.setName("Renamed server");
        assetRepository.save(created);

        Asset updated = assetRepository.findById(id).orElseThrow();
        assertThat(updated.getCreatedAt()).isEqualTo(createdAt);
        assertThat(updated.getUpdatedAt()).isAfter(firstUpdatedAt);
    }

    @Test
    void concurrentModificationOfAnIncidentFailsWithOptimisticLocking() {
        Long id = incidentRepository.save(newIncident()).getId();
        TransactionTemplate first = new TransactionTemplate(transactionManager);
        TransactionTemplate second = new TransactionTemplate(transactionManager);
        second.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        // Both transactions read version 0; the second one commits while the first is still open.
        assertThatThrownBy(() -> first.executeWithoutResult(outer -> {
            Incident stale = incidentRepository.findById(id).orElseThrow();
            second.executeWithoutResult(inner ->
                    incidentRepository.findById(id).orElseThrow().setAssignee("first writer"));
            stale.setAssignee("late writer");
        })).isInstanceOf(OptimisticLockingFailureException.class);

        Incident stored = incidentRepository.findById(id).orElseThrow();
        assertThat(stored.getAssignee()).isEqualTo("first writer");
        assertThat(stored.getVersion()).isEqualTo(1L);
    }

    private static Incident newIncident() {
        return Incident.builder()
                .title("High CPU")
                .severity(IncidentSeverity.HIGH)
                .status(IncidentStatus.OPEN)
                .build();
    }
}
