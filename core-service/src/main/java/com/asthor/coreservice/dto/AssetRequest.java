package com.asthor.coreservice.dto;

import com.asthor.coreservice.domain.enums.AssetStatus;
import com.asthor.coreservice.domain.enums.AssetType;
import com.asthor.coreservice.dto.validation.AssignableAssetStatus;
import com.asthor.coreservice.dto.validation.StorableText;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Body of {@code POST /assets} and {@code PUT /assets/{id}}. */
public record AssetRequest(
        @NotBlank(message = "Name is mandatory")
        @Size(max = 255, message = "Name must be at most 255 characters")
        @StorableText
        String name,

        @NotNull(message = "Type is mandatory")
        AssetType type,

        @Size(max = 255, message = "IP address must be at most 255 characters")
        @StorableText
        String ipAddress,

        @NotNull(message = "Status is mandatory")
        @AssignableAssetStatus
        AssetStatus status) {
}
