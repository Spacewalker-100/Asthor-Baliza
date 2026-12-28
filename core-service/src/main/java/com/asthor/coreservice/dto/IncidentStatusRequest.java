package com.asthor.coreservice.dto;

import com.asthor.coreservice.domain.enums.IncidentStatus;
import jakarta.validation.constraints.NotNull;

public record IncidentStatusRequest(
        @NotNull(message = "Status is mandatory")
        IncidentStatus status) {
}
