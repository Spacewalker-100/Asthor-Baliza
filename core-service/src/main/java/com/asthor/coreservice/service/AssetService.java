package com.asthor.coreservice.service;

import com.asthor.coreservice.domain.entity.Asset;
import com.asthor.coreservice.domain.enums.AssetStatus;
import com.asthor.coreservice.domain.enums.IncidentStatus;
import com.asthor.coreservice.dto.AssetRequest;
import com.asthor.coreservice.dto.AssetResponse;
import com.asthor.coreservice.dto.PageResponse;
import com.asthor.coreservice.exception.AssetDecommissionedException;
import com.asthor.coreservice.exception.AssetHasActiveIncidentsException;
import com.asthor.coreservice.exception.AssetNotFoundException;
import com.asthor.coreservice.repository.AssetRepository;
import com.asthor.coreservice.repository.IncidentRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Set;

@Service
@RequiredArgsConstructor
public class AssetService {

    // Incidents that block decommissioning (decision D2).
    private static final Set<IncidentStatus> ACTIVE_INCIDENT_STATUSES =
            Set.of(IncidentStatus.OPEN, IncidentStatus.IN_PROGRESS);

    private final AssetRepository assetRepository;
    private final IncidentRepository incidentRepository;

    @Transactional
    public AssetResponse createAsset(AssetRequest request) {
        Asset asset = new Asset();
        apply(request, asset);
        return toResponse(assetRepository.save(asset));
    }

    @Transactional(readOnly = true)
    public PageResponse<AssetResponse> getAssets(int page, int size) {
        return PageResponse.from(assetRepository.findAll(PageRequest.of(page, size, Sort.by("id")))
                .map(this::toResponse));
    }

    @Transactional(readOnly = true)
    public AssetResponse getAssetById(Long id) {
        return assetRepository.findById(id)
                .map(this::toResponse)
                .orElseThrow(() -> new AssetNotFoundException(id));
    }

    @Transactional
    public AssetResponse updateAsset(Long id, AssetRequest request) {
        Asset asset = lockModifiableAsset(id);
        apply(request, asset);
        // Flush before mapping, otherwise the response carries the previous updatedAt.
        return toResponse(assetRepository.saveAndFlush(asset));
    }

    @Transactional
    public AssetResponse decommissionAsset(Long id) {
        Asset asset = lockModifiableAsset(id);
        // The row is already locked, so this query sees every incident committed before the lock.
        if (incidentRepository.existsByAssetIdAndStatusIn(id, ACTIVE_INCIDENT_STATUSES)) {
            throw new AssetHasActiveIncidentsException(id);
        }
        asset.setStatus(AssetStatus.DECOMMISSIONED);
        return toResponse(assetRepository.saveAndFlush(asset));
    }

    // Without the lock, a concurrent edit could bring a just decommissioned asset back.
    private Asset lockModifiableAsset(Long id) {
        Asset asset = assetRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new AssetNotFoundException(id));
        if (asset.getStatus() == AssetStatus.DECOMMISSIONED) {
            throw new AssetDecommissionedException(id);
        }
        return asset;
    }

    private static void apply(AssetRequest request, Asset asset) {
        asset.setName(request.name());
        asset.setType(request.type());
        asset.setIpAddress(request.ipAddress());
        asset.setStatus(request.status());
    }

    private AssetResponse toResponse(Asset asset) {
        return new AssetResponse(asset.getId(), asset.getName(), asset.getType(), asset.getIpAddress(),
                asset.getStatus(), asset.getCreatedAt(), asset.getUpdatedAt());
    }
}
