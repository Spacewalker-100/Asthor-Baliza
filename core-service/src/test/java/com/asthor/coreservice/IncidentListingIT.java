package com.asthor.coreservice;

import com.asthor.coreservice.domain.entity.Asset;
import com.asthor.coreservice.domain.enums.AssetStatus;
import com.asthor.coreservice.domain.enums.AssetType;
import com.asthor.coreservice.domain.enums.IncidentSeverity;
import com.asthor.coreservice.domain.enums.IncidentStatus;
import com.asthor.coreservice.dto.IncidentRequest;
import com.asthor.coreservice.dto.IncidentResponse;
import com.asthor.coreservice.dto.PageResponse;
import com.asthor.coreservice.repository.AssetRepository;
import com.asthor.coreservice.service.IncidentService;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.temporal.ChronoUnit;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

// Not @Transactional: each service call runs in its own transaction, as behind the API.
@SpringBootTest
@Import(PostgresTestConfiguration.class)
class IncidentListingIT {

    @Autowired
    private IncidentService incidentService;

    @Autowired
    private AssetRepository assetRepository;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @Autowired
    private JdbcTemplate jdbc;

    private Long firstAsset;
    private Long oldest;
    private Long tiedLow;
    private Long tiedHigh;
    private String owner;

    // Other IT classes share the database, so every query filters by an assignee used only here.
    @BeforeEach
    void createIncidents() {
        owner = "listing-" + System.nanoTime();
        firstAsset = newAsset();
        oldest = newIncident(firstAsset, IncidentSeverity.HIGH);
        tiedLow = newIncident(newAsset(), IncidentSeverity.LOW);
        tiedHigh = newIncident(newAsset(), IncidentSeverity.HIGH);
        for (Long id : List.of(oldest, tiedLow, tiedHigh)) {
            incidentService.assign(id, owner);
        }
        setCreatedAt(oldest, "2026-01-01T00:00:00Z");
        setCreatedAt(tiedLow, "2026-02-01T00:00:00Z");
        setCreatedAt(tiedHigh, "2026-02-01T00:00:00Z");
    }

    @Test
    void ordersByCreationDateAndBreaksTiesById() {
        assertThat(ids(list(null, null, null, 0, 20, Sort.Direction.DESC))).containsExactly(tiedHigh, tiedLow, oldest);
        assertThat(ids(list(null, null, null, 0, 20, Sort.Direction.ASC))).containsExactly(oldest, tiedLow, tiedHigh);
    }

    @Test
    void combinesFiltersAndPaginates() {
        incidentService.changeStatus(tiedHigh, IncidentStatus.IN_PROGRESS);

        assertThat(ids(list(IncidentStatus.OPEN, IncidentSeverity.HIGH, null, 0, 20, Sort.Direction.DESC)))
                .containsExactly(oldest);
        assertThat(ids(list(null, null, firstAsset, 0, 20, Sort.Direction.DESC))).containsExactly(oldest);

        PageResponse<IncidentResponse> secondPage = list(null, null, null, 1, 2, Sort.Direction.DESC);
        assertThat(ids(secondPage)).containsExactly(oldest);
        assertThat(secondPage.totalElements()).isEqualTo(3);
        assertThat(secondPage.totalPages()).isEqualTo(2);
    }

    @Test
    void listingDoesNotLoadTheAssetsOneByOne() {
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
        try {
            statistics.clear();

            // A full page forces the count query too.
            PageResponse<IncidentResponse> page = list(null, null, null, 0, 3, Sort.Direction.DESC);

            assertThat(page.content()).extracting(IncidentResponse::assetId).doesNotContainNull().hasSize(3);
            assertThat(statistics.getPrepareStatementCount()).isLessThanOrEqualTo(2);
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }

    @Test
    void writesAnswerWithTheStoredDates() {
        IncidentResponse resolved = incidentService.changeStatus(
                incidentService.changeStatus(oldest, IncidentStatus.IN_PROGRESS).id(), IncidentStatus.RESOLVED);
        IncidentResponse stored = incidentService.getIncident(oldest);

        assertThat(resolved.updatedAt()).isAfter(resolved.createdAt());
        assertThat(stored.status()).isEqualTo(IncidentStatus.RESOLVED);
        // PostgreSQL keeps microseconds.
        assertThat(stored.updatedAt()).isCloseTo(resolved.updatedAt(), within(1, ChronoUnit.MICROS));
        assertThat(stored.resolvedAt()).isCloseTo(resolved.resolvedAt(), within(1, ChronoUnit.MICROS));
    }

    private PageResponse<IncidentResponse> list(IncidentStatus status, IncidentSeverity severity, Long assetId,
            int page, int size, Sort.Direction direction) {
        return incidentService.listIncidents(status, severity, assetId, owner, page, size, direction);
    }

    private static List<Long> ids(PageResponse<IncidentResponse> page) {
        return page.content().stream().map(IncidentResponse::id).toList();
    }

    private Long newAsset() {
        return assetRepository.save(Asset.builder()
                .name("Listed server")
                .type(AssetType.SERVER)
                .status(AssetStatus.ACTIVE)
                .build()).getId();
    }

    private Long newIncident(Long assetId, IncidentSeverity severity) {
        return incidentService.createIncident(new IncidentRequest("Listed", null, severity, assetId)).id();
    }

    private void setCreatedAt(Long id, String instant) {
        jdbc.update("UPDATE asthor.incidents SET created_at = CAST(? AS TIMESTAMPTZ) WHERE id = ?", instant, id);
    }
}
