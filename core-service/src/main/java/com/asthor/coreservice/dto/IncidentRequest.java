package com.asthor.coreservice.dto;

import com.asthor.coreservice.domain.enums.IncidentSeverity;
import com.asthor.coreservice.dto.validation.StorableText;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record IncidentRequest(
        @NotBlank(message = "Title is mandatory")
        @Size(max = 255, message = "Title must be at most 255 characters")
        @StorableText
        String title,

        @Size(max = 5000, message = "Description must be at most 5000 characters")
        @StorableText
        String description,

        @NotNull(message = "Severity is mandatory")
        IncidentSeverity severity,

        Long assetId) {
}
