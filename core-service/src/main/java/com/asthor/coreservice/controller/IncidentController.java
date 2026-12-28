package com.asthor.coreservice.controller;

import com.asthor.coreservice.domain.enums.IncidentSeverity;
import com.asthor.coreservice.domain.enums.IncidentStatus;
import com.asthor.coreservice.dto.AssigneeRequest;
import com.asthor.coreservice.dto.IncidentRequest;
import com.asthor.coreservice.dto.IncidentResponse;
import com.asthor.coreservice.dto.IncidentStatusRequest;
import com.asthor.coreservice.dto.PageResponse;
import com.asthor.coreservice.dto.validation.StorableText;
import com.asthor.coreservice.service.IncidentService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;

@RestController
@RequestMapping("/api/v1/incidents")
@RequiredArgsConstructor
public class IncidentController {

    private static final int MAX_SIZE = 100;
    // Keeps page * size within an int, the limit of a query offset.
    private static final int MAX_PAGE = Integer.MAX_VALUE / MAX_SIZE;

    private final IncidentService incidentService;

    @PostMapping
    public ResponseEntity<IncidentResponse> createIncident(@Valid @RequestBody IncidentRequest request) {
        IncidentResponse created = incidentService.createIncident(request);
        // Relative on purpose: behind the gateway an absolute URL would point to this service.
        return ResponseEntity.created(URI.create("/api/v1/incidents/" + created.id())).body(created);
    }

    @GetMapping
    public PageResponse<IncidentResponse> listIncidents(
            @RequestParam(required = false) IncidentStatus status,
            @RequestParam(required = false) IncidentSeverity severity,
            @RequestParam(required = false) Long assetId,
            @RequestParam(required = false) @StorableText String assignee,
            @RequestParam(defaultValue = "0")
            @Min(value = 0, message = "Page must not be negative")
            @Max(value = MAX_PAGE, message = "Page is too large")
            int page,
            @RequestParam(defaultValue = "20")
            @Min(value = 1, message = "Size must be at least 1")
            @Max(value = MAX_SIZE, message = "Size must be at most 100")
            int size,
            @RequestParam(defaultValue = "createdAt,desc")
            @Pattern(regexp = "createdAt,(asc|desc)", message = "Sort must be createdAt,asc or createdAt,desc")
            String sort) {
        Sort.Direction direction = sort.endsWith(",asc") ? Sort.Direction.ASC : Sort.Direction.DESC;
        return incidentService.listIncidents(status, severity, assetId, assignee, page, size, direction);
    }

    @GetMapping("/{id}")
    public IncidentResponse getIncident(@PathVariable Long id) {
        return incidentService.getIncident(id);
    }

    @PutMapping("/{id}/assignee")
    public IncidentResponse assign(@PathVariable Long id, @Valid @RequestBody AssigneeRequest request) {
        return incidentService.assign(id, request.assignee());
    }

    @PutMapping("/{id}/status")
    public IncidentResponse changeStatus(@PathVariable Long id, @Valid @RequestBody IncidentStatusRequest request) {
        return incidentService.changeStatus(id, request.status());
    }
}
