package com.asthor.coreservice.dto;

import com.asthor.coreservice.domain.enums.AssetStatus;
import com.asthor.coreservice.domain.enums.AssetType;

import java.time.Instant;

public record AssetResponse(
        Long id,
        String name,
        AssetType type,
        String ipAddress,
        AssetStatus status,
        Instant createdAt,
        Instant updatedAt) {
}
