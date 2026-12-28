package com.asthor.coreservice.service;

import com.asthor.coreservice.domain.entity.Asset;
import com.asthor.coreservice.domain.enums.AssetStatus;
import com.asthor.coreservice.domain.enums.AssetType;
import com.asthor.coreservice.domain.enums.IncidentStatus;
import com.asthor.coreservice.dto.AssetRequest;
import com.asthor.coreservice.dto.AssetResponse;
import com.asthor.coreservice.dto.PageResponse;
import com.asthor.coreservice.exception.AssetDecommissionedException;
import com.asthor.coreservice.exception.AssetHasActiveIncidentsException;
import com.asthor.coreservice.exception.AssetNotFoundException;
import com.asthor.coreservice.repository.AssetRepository;
import com.asthor.coreservice.repository.IncidentRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

import java.util.Collections;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AssetServiceTest {

    private static final AssetRequest REQUEST =
            new AssetRequest("Renamed", AssetType.DATABASE, "10.0.0.2", AssetStatus.UNDER_MAINTENANCE);

    @Mock
    private AssetRepository assetRepository;

    @Mock
    private IncidentRepository incidentRepository;

    @InjectMocks
    private AssetService assetService;

    @Test
    void getAssetByIdFailsWhenAssetDoesNotExist() {
        when(assetRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> assetService.getAssetById(99L))
                .isInstanceOf(AssetNotFoundException.class);
    }

    @Test
    void createCopiesEveryRequestField() {
        when(assetRepository.save(any(Asset.class))).thenAnswer(invocation -> invocation.getArgument(0));

        AssetResponse response = assetService.createAsset(REQUEST);

        assertMatchesRequest(response);
    }

    @Test
    void listAsksForTheRequestedPageOrderedById() {
        PageRequest pageable = PageRequest.of(1, 20, Sort.by("id"));
        when(assetRepository.findAll(pageable))
                .thenReturn(new PageImpl<>(Collections.nCopies(5, asset(AssetStatus.ACTIVE)), pageable, 25));

        PageResponse<AssetResponse> page = assetService.getAssets(1, 20);

        assertThat(page.content()).extracting(AssetResponse::id).hasSize(5).containsOnly(1L);
        assertThat(page.page()).isEqualTo(1);
        assertThat(page.size()).isEqualTo(20);
        assertThat(page.totalElements()).isEqualTo(25);
        assertThat(page.totalPages()).isEqualTo(2);
    }

    @Test
    void updateChangesTheLockedAsset() {
        Asset asset = asset(AssetStatus.ACTIVE);
        when(assetRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(asset));
        when(assetRepository.saveAndFlush(asset)).thenReturn(asset);

        AssetResponse response = assetService.updateAsset(1L, REQUEST);

        assertMatchesRequest(response);
        verify(assetRepository).saveAndFlush(asset);
    }

    @Test
    void updateOfADecommissionedAssetChangesNothing() {
        Asset asset = asset(AssetStatus.DECOMMISSIONED);
        when(assetRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(asset));

        assertThatThrownBy(() -> assetService.updateAsset(1L, REQUEST))
                .isInstanceOf(AssetDecommissionedException.class);

        assertThat(asset.getName()).isEqualTo("Server");
        assertThat(asset.getStatus()).isEqualTo(AssetStatus.DECOMMISSIONED);
        verify(assetRepository, never()).saveAndFlush(any());
    }

    @Test
    void updateOfAMissingAssetFails() {
        when(assetRepository.findByIdForUpdate(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> assetService.updateAsset(99L, REQUEST))
                .isInstanceOf(AssetNotFoundException.class);
    }

    @Test
    void decommissionChangesOnlyTheStatus() {
        Asset asset = asset(AssetStatus.ACTIVE);
        when(assetRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(asset));
        when(incidentRepository.existsByAssetIdAndStatusIn(1L,
                Set.of(IncidentStatus.OPEN, IncidentStatus.IN_PROGRESS))).thenReturn(false);
        when(assetRepository.saveAndFlush(asset)).thenReturn(asset);

        AssetResponse response = assetService.decommissionAsset(1L);

        assertThat(response.status()).isEqualTo(AssetStatus.DECOMMISSIONED);
        assertThat(response.name()).isEqualTo("Server");
        verify(assetRepository).saveAndFlush(asset);
    }

    @Test
    void decommissionWithActiveIncidentsKeepsTheStatus() {
        Asset asset = asset(AssetStatus.ACTIVE);
        when(assetRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(asset));
        when(incidentRepository.existsByAssetIdAndStatusIn(1L,
                Set.of(IncidentStatus.OPEN, IncidentStatus.IN_PROGRESS))).thenReturn(true);

        assertThatThrownBy(() -> assetService.decommissionAsset(1L))
                .isInstanceOf(AssetHasActiveIncidentsException.class);

        assertThat(asset.getStatus()).isEqualTo(AssetStatus.ACTIVE);
        verify(assetRepository, never()).saveAndFlush(any());
    }

    @Test
    void repeatedDecommissionFails() {
        when(assetRepository.findByIdForUpdate(1L))
                .thenReturn(Optional.of(asset(AssetStatus.DECOMMISSIONED)));

        assertThatThrownBy(() -> assetService.decommissionAsset(1L))
                .isInstanceOf(AssetDecommissionedException.class);

        verifyNoInteractions(incidentRepository);
    }

    @Test
    void decommissionOfAMissingAssetFails() {
        when(assetRepository.findByIdForUpdate(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> assetService.decommissionAsset(99L))
                .isInstanceOf(AssetNotFoundException.class);
    }

    private static void assertMatchesRequest(AssetResponse response) {
        assertThat(response.name()).isEqualTo(REQUEST.name());
        assertThat(response.type()).isEqualTo(REQUEST.type());
        assertThat(response.ipAddress()).isEqualTo(REQUEST.ipAddress());
        assertThat(response.status()).isEqualTo(REQUEST.status());
    }

    private static Asset asset(AssetStatus status) {
        return Asset.builder().id(1L).name("Server").type(AssetType.SERVER).status(status).build();
    }
}
