package com.asthor.coreservice;

import com.asthor.coreservice.domain.entity.Incident;
import com.asthor.coreservice.domain.enums.AssetStatus;
import com.asthor.coreservice.domain.enums.AssetType;
import com.asthor.coreservice.domain.enums.IncidentSeverity;
import com.asthor.coreservice.domain.enums.IncidentStatus;
import com.asthor.coreservice.dto.AssetRequest;
import com.asthor.coreservice.dto.AssetResponse;
import com.asthor.coreservice.exception.AssetDecommissionedException;
import com.asthor.coreservice.repository.AssetRepository;
import com.asthor.coreservice.repository.IncidentRepository;
import com.asthor.coreservice.service.AssetService;
import com.asthor.coreservice.service.IncidentService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.SQLException;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@Import(PostgresTestConfiguration.class)
class AssetDecommissionIT {

    @Autowired
    private AssetService assetService;

    @Autowired
    private IncidentService incidentService;

    @Autowired
    private AssetRepository assetRepository;

    @Autowired
    private IncidentRepository incidentRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private JdbcTemplate jdbc;

    @ParameterizedTest
    @CsvSource({"OPEN, true", "IN_PROGRESS, true", "RESOLVED, false", "CLOSED, false"})
    void onlyOpenAndInProgressIncidentsAreActive(IncidentStatus status, boolean active) {
        Long assetId = createAsset().id();
        incidentRepository.save(Incident.builder()
                .title("High CPU")
                .severity(IncidentSeverity.HIGH)
                .status(status)
                .asset(assetRepository.getReferenceById(assetId))
                .build());

        assertThat(incidentRepository.existsByAssetIdAndStatusIn(assetId,
                Set.of(IncidentStatus.OPEN, IncidentStatus.IN_PROGRESS))).isEqualTo(active);
    }

    @Test
    void anIncidentCannotBeReopenedOnceItsAssetIsDecommissioned() {
        Long assetId = createAsset().id();
        Long incidentId = incidentRepository.save(Incident.builder()
                .title("High CPU")
                .severity(IncidentSeverity.HIGH)
                .status(IncidentStatus.RESOLVED)
                .asset(assetRepository.getReferenceById(assetId))
                .build()).getId();
        assetService.decommissionAsset(assetId);

        assertThatThrownBy(() -> incidentService.changeStatus(incidentId, IncidentStatus.IN_PROGRESS))
                .isInstanceOf(AssetDecommissionedException.class);
        assertThat(incidentRepository.findById(incidentId).orElseThrow().getStatus())
                .isEqualTo(IncidentStatus.RESOLVED);
    }

    // The response must carry the same updatedAt that was stored, not the previous one.
    @Test
    void writesReturnTheStoredUpdatedAt() {
        AssetResponse created = createAsset();

        AssetResponse updated = assetService.updateAsset(created.id(),
                new AssetRequest("Renamed", AssetType.SERVER, null, AssetStatus.ACTIVE));
        AssetResponse stored = assetService.getAssetById(created.id());
        assertThat(updated.updatedAt()).isAfter(created.updatedAt()).isEqualTo(stored.updatedAt());
        assertThat(stored.createdAt()).isEqualTo(created.createdAt());

        AssetResponse decommissioned = assetService.decommissionAsset(created.id());
        assertThat(decommissioned.updatedAt())
                .isAfter(updated.updatedAt())
                .isEqualTo(assetService.getAssetById(created.id()).updatedAt());
    }

    // An incident being created asks for a share lock on the asset row: it must wait for the decommission.
    @Test
    void findByIdForUpdateBlocksShareLocksOnTheAsset() {
        Long id = createAsset().id();
        String shareLock = "SELECT id FROM asthor.assets WHERE id = ? FOR SHARE NOWAIT";
        TransactionTemplate holder = new TransactionTemplate(transactionManager);
        TransactionTemplate other = new TransactionTemplate(transactionManager);
        other.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        holder.executeWithoutResult(status -> {
            assetRepository.findByIdForUpdate(id).orElseThrow();
            assertThatThrownBy(() -> other.executeWithoutResult(
                    inner -> jdbc.queryForObject(shareLock, Long.class, id)))
                    .isInstanceOf(DataAccessException.class)
                    .rootCause()
                    .isInstanceOfSatisfying(SQLException.class,
                            // lock_not_available
                            error -> assertThat(error.getSQLState()).isEqualTo("55P03"));
        });

        assertThat(jdbc.queryForObject(shareLock, Long.class, id)).isEqualTo(id);
    }

    private AssetResponse createAsset() {
        return assetService.createAsset(new AssetRequest("Server", AssetType.SERVER, null, AssetStatus.ACTIVE));
    }
}
