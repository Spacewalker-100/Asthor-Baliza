package com.asthor.coreservice.dto;

import com.asthor.coreservice.domain.enums.IncidentSeverity;
import com.asthor.coreservice.domain.enums.IncidentStatus;

import java.time.Instant;

public record IncidentResponse(
        Long id,
        String title,
        String description,
        IncidentSeverity severity,
        IncidentStatus status,
        String assignee,
        Long assetId,
        Instant createdAt,
        Instant updatedAt,
        Instant slaDueDate,
        Instant resolvedAt,
        Instant closedAt) {
}
