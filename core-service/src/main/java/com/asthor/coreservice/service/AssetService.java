package com.asthor.coreservice.service;

import com.asthor.coreservice.domain.entity.Asset;
import com.asthor.coreservice.dto.AssetDTO;
import com.asthor.coreservice.exception.AssetNotFoundException;
import com.asthor.coreservice.repository.AssetRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class AssetService {

    private final AssetRepository assetRepository;

    @Transactional
    public AssetDTO createAsset(AssetDTO assetDTO) {
        Asset asset = Asset.builder()
                .name(assetDTO.getName())
                .type(assetDTO.getType())
                .ipAddress(assetDTO.getIpAddress())
                .status(assetDTO.getStatus())
                .build();

        Asset savedAsset = assetRepository.save(asset);
        return mapToDTO(savedAsset);
    }

    @Transactional(readOnly = true)
    public List<AssetDTO> getAllAssets() {
        return assetRepository.findAll().stream()
                .map(this::mapToDTO)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public AssetDTO getAssetById(Long id) {
        return assetRepository.findById(id)
                .map(this::mapToDTO)
                .orElseThrow(() -> new AssetNotFoundException(id));
    }

    public AssetDTO mapToDTO(Asset asset) {
        return AssetDTO.builder()
                .id(asset.getId())
                .name(asset.getName())
                .type(asset.getType())
                .ipAddress(asset.getIpAddress())
                .status(asset.getStatus())
                .createdAt(asset.getCreatedAt())
                .build();
    }
}
