package com.asthor.coreservice.service;

import com.asthor.coreservice.domain.entity.Asset;
import com.asthor.coreservice.domain.entity.Incident;
import com.asthor.coreservice.domain.enums.AssetStatus;
import com.asthor.coreservice.domain.enums.IncidentSeverity;
import com.asthor.coreservice.domain.enums.IncidentStatus;
import com.asthor.coreservice.dto.IncidentRequest;
import com.asthor.coreservice.dto.IncidentResponse;
import com.asthor.coreservice.exception.AssetDecommissionedException;
import com.asthor.coreservice.exception.AssetNotFoundException;
import com.asthor.coreservice.exception.IncidentNotAssignableException;
import com.asthor.coreservice.exception.IncidentNotFoundException;
import com.asthor.coreservice.exception.InvalidStatusTransitionException;
import com.asthor.coreservice.repository.AssetRepository;
import com.asthor.coreservice.repository.IncidentRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class IncidentServiceTest {

    @Mock
    private IncidentRepository incidentRepository;

    @Mock
    private AssetRepository assetRepository;

    @InjectMocks
    private IncidentService incidentService;

    @Test
    void createsAnOpenIncidentWithoutAssetNorDueDate() {
        when(incidentRepository.save(any(Incident.class))).thenAnswer(call -> call.getArgument(0));

        IncidentResponse created = incidentService.createIncident(request(null));

        assertThat(created.status()).isEqualTo(IncidentStatus.OPEN);
        assertThat(created.severity()).isEqualTo(IncidentSeverity.HIGH);
        assertThat(created.slaDueDate()).isNull();
        assertThat(created.assetId()).isNull();
        verifyNoInteractions(assetRepository);
    }

    @Test
    void locksTheAssetWhenCreatingAnIncidentForIt() {
        when(assetRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(asset(AssetStatus.ACTIVE)));
        when(incidentRepository.save(any(Incident.class))).thenAnswer(call -> call.getArgument(0));

        assertThat(incidentService.createIncident(request(1L)).assetId()).isEqualTo(1L);
    }

    @Test
    void rejectsAnUnknownAsset() {
        when(assetRepository.findByIdForUpdate(1L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> incidentService.createIncident(request(1L)))
                .isInstanceOf(AssetNotFoundException.class);
        verify(incidentRepository, never()).save(any());
    }

    @Test
    void rejectsADecommissionedAsset() {
        when(assetRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(asset(AssetStatus.DECOMMISSIONED)));

        assertThatThrownBy(() -> incidentService.createIncident(request(1L)))
                .isInstanceOf(AssetDecommissionedException.class);
        verify(incidentRepository, never()).save(any());
    }

    @Test
    void rejectsAnUnknownIncident() {
        when(incidentRepository.findById(9L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> incidentService.getIncident(9L)).isInstanceOf(IncidentNotFoundException.class);
        assertThatThrownBy(() -> incidentService.assign(9L, "ana")).isInstanceOf(IncidentNotFoundException.class);
        assertThatThrownBy(() -> incidentService.changeStatus(9L, IncidentStatus.IN_PROGRESS))
                .isInstanceOf(IncidentNotFoundException.class);
    }

    @ParameterizedTest
    @EnumSource(names = {"OPEN", "IN_PROGRESS"})
    void assignsAndReassignsWithoutChangingTheStatus(IncidentStatus status) {
        stored(status);

        assertThat(incidentService.assign(1L, "ana").assignee()).isEqualTo("ana");
        IncidentResponse reassigned = incidentService.assign(1L, "luis");

        assertThat(reassigned.assignee()).isEqualTo("luis");
        assertThat(reassigned.status()).isEqualTo(status);
    }

    @ParameterizedTest
    @EnumSource(names = {"RESOLVED", "CLOSED"})
    void doesNotAssignResolvedOrClosedIncidents(IncidentStatus status) {
        Incident incident = stored(status);

        assertThatThrownBy(() -> incidentService.assign(1L, "ana"))
                .isInstanceOf(IncidentNotAssignableException.class);
        assertThat(incident.getAssignee()).isNull();
    }

    @ParameterizedTest
    @CsvSource({
            "OPEN, OPEN", "OPEN, RESOLVED", "OPEN, CLOSED",
            "IN_PROGRESS, OPEN", "IN_PROGRESS, IN_PROGRESS", "IN_PROGRESS, CLOSED",
            "RESOLVED, OPEN", "RESOLVED, RESOLVED",
            "CLOSED, OPEN", "CLOSED, IN_PROGRESS", "CLOSED, RESOLVED", "CLOSED, CLOSED"
    })
    void aForbiddenTransitionChangesNothing(IncidentStatus from, IncidentStatus to) {
        Incident incident = stored(from);

        assertThatThrownBy(() -> incidentService.changeStatus(1L, to))
                .isInstanceOf(InvalidStatusTransitionException.class);
        assertThat(incident.getStatus()).isEqualTo(from);
        assertThat(incident.getResolvedAt()).isNull();
        assertThat(incident.getClosedAt()).isNull();
        verify(incidentRepository, never()).flush();
    }

    @Test
    void recordsResolutionAndClosingDates() {
        stored(IncidentStatus.OPEN);
        Instant before = Instant.now();

        assertThat(incidentService.changeStatus(1L, IncidentStatus.IN_PROGRESS).resolvedAt()).isNull();
        IncidentResponse resolved = incidentService.changeStatus(1L, IncidentStatus.RESOLVED);
        IncidentResponse closed = incidentService.changeStatus(1L, IncidentStatus.CLOSED);

        assertThat(resolved.resolvedAt()).isBetween(before, Instant.now());
        assertThat(resolved.closedAt()).isNull();
        assertThat(closed.status()).isEqualTo(IncidentStatus.CLOSED);
        assertThat(closed.resolvedAt()).isEqualTo(resolved.resolvedAt());
        assertThat(closed.closedAt()).isBetween(before, Instant.now());
    }

    @Test
    void reopeningClearsTheResolutionDate() {
        Incident incident = stored(IncidentStatus.RESOLVED);
        incident.setResolvedAt(Instant.parse("2026-12-01T10:00:00Z"));

        IncidentResponse reopened = incidentService.changeStatus(1L, IncidentStatus.IN_PROGRESS);

        assertThat(reopened.status()).isEqualTo(IncidentStatus.IN_PROGRESS);
        assertThat(reopened.resolvedAt()).isNull();
    }

    private Incident stored(IncidentStatus status) {
        Incident incident = Incident.builder()
                .id(1L)
                .title("High CPU")
                .severity(IncidentSeverity.HIGH)
                .status(status)
                .build();
        when(incidentRepository.findById(1L)).thenReturn(Optional.of(incident));
        return incident;
    }

    @Test
    void rejectsReopeningWhenTheAssetIsDecommissioned() {
        Instant resolvedAt = Instant.parse("2026-12-28T10:00:00Z");
        Incident incident = Incident.builder().id(1L).status(IncidentStatus.RESOLVED).resolvedAt(resolvedAt)
                .asset(asset(AssetStatus.DECOMMISSIONED)).build();
        when(incidentRepository.findById(1L)).thenReturn(Optional.of(incident));
        when(assetRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(incident.getAsset()));

        assertThatThrownBy(() -> incidentService.changeStatus(1L, IncidentStatus.IN_PROGRESS))
                .isInstanceOf(AssetDecommissionedException.class);
        assertThat(incident.getStatus()).isEqualTo(IncidentStatus.RESOLVED);
        assertThat(incident.getResolvedAt()).isEqualTo(resolvedAt);
    }

    @Test
    void closesAResolvedIncidentEvenIfItsAssetIsDecommissioned() {
        Incident incident = Incident.builder().id(1L).status(IncidentStatus.RESOLVED)
                .asset(asset(AssetStatus.DECOMMISSIONED)).build();
        when(incidentRepository.findById(1L)).thenReturn(Optional.of(incident));

        assertThat(incidentService.changeStatus(1L, IncidentStatus.CLOSED).status()).isEqualTo(IncidentStatus.CLOSED);
        verifyNoInteractions(assetRepository);
    }

    private static Asset asset(AssetStatus status) {
        return Asset.builder().id(1L).status(status).build();
    }

    private static IncidentRequest request(Long assetId) {
        return new IncidentRequest("High CPU", null, IncidentSeverity.HIGH, assetId);
    }
}
