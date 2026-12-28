package com.asthor.coreservice.service;

import com.asthor.coreservice.domain.entity.Asset;
import com.asthor.coreservice.domain.entity.Incident;
import com.asthor.coreservice.domain.enums.AssetStatus;
import com.asthor.coreservice.domain.enums.IncidentSeverity;
import com.asthor.coreservice.domain.enums.IncidentStatus;
import com.asthor.coreservice.dto.IncidentRequest;
import com.asthor.coreservice.dto.IncidentResponse;
import com.asthor.coreservice.dto.PageResponse;
import com.asthor.coreservice.exception.AssetDecommissionedException;
import com.asthor.coreservice.exception.AssetNotFoundException;
import com.asthor.coreservice.exception.IncidentNotAssignableException;
import com.asthor.coreservice.exception.IncidentNotFoundException;
import com.asthor.coreservice.exception.InvalidStatusTransitionException;
import com.asthor.coreservice.repository.AssetRepository;
import com.asthor.coreservice.repository.IncidentRepository;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class IncidentService {

    private final IncidentRepository incidentRepository;
    private final AssetRepository assetRepository;

    @Transactional
    public IncidentResponse createIncident(IncidentRequest request) {
        Incident incident = Incident.builder()
                .title(request.title())
                .description(request.description())
                .severity(request.severity())
                .status(IncidentStatus.OPEN)
                .asset(request.assetId() == null ? null : lockUsableAsset(request.assetId()))
                .build();
        return toResponse(incidentRepository.save(incident));
    }

    @Transactional(readOnly = true)
    public IncidentResponse getIncident(Long id) {
        return toResponse(find(id));
    }

    /** Filters are optional and combined with "and"; ties on the creation date are broken by id. */
    @Transactional(readOnly = true)
    public PageResponse<IncidentResponse> listIncidents(IncidentStatus status, IncidentSeverity severity,
            Long assetId, String assignee, int page, int size, Sort.Direction direction) {
        PageRequest pageRequest = PageRequest.of(page, size, Sort.by(direction, "createdAt", "id"));
        return PageResponse.from(incidentRepository
                .findAll(matching(status, severity, assetId, assignee), pageRequest)
                .map(this::toResponse));
    }

    @Transactional
    public IncidentResponse assign(Long id, String assignee) {
        Incident incident = find(id);
        if (!incident.getStatus().isAssignable()) {
            throw new IncidentNotAssignableException(id, incident.getStatus());
        }
        incident.setAssignee(assignee);
        return flushAndMap(incident);
    }

    @Transactional
    public IncidentResponse changeStatus(Long id, IncidentStatus target) {
        Incident incident = find(id);
        if (!incident.getStatus().canTransitionTo(target)) {
            throw new InvalidStatusTransitionException(incident.getStatus(), target);
        }
        boolean reopening = incident.getStatus() == IncidentStatus.RESOLVED && target == IncidentStatus.IN_PROGRESS;
        if (reopening && incident.getAsset() != null) {
            lockUsableAsset(incident.getAsset().getId());
        }
        incident.setStatus(target);
        switch (target) {
            case RESOLVED -> incident.setResolvedAt(Instant.now());
            case CLOSED -> incident.setClosedAt(Instant.now());
            // Reopening: the previous resolution no longer applies.
            case IN_PROGRESS -> incident.setResolvedAt(null);
            case OPEN -> { }
        }
        return flushAndMap(incident);
    }

    private Incident find(Long id) {
        return incidentRepository.findById(id).orElseThrow(() -> new IncidentNotFoundException(id));
    }

    // The row lock keeps the asset from being decommissioned until the incident change is committed.
    private Asset lockUsableAsset(Long assetId) {
        Asset asset = assetRepository.findByIdForUpdate(assetId)
                .orElseThrow(() -> new AssetNotFoundException(assetId));
        if (asset.getStatus() == AssetStatus.DECOMMISSIONED) {
            throw new AssetDecommissionedException(assetId);
        }
        return asset;
    }

    private static Specification<Incident> matching(IncidentStatus status, IncidentSeverity severity,
            Long assetId, String assignee) {
        return (root, query, builder) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (status != null) {
                predicates.add(builder.equal(root.get("status"), status));
            }
            if (severity != null) {
                predicates.add(builder.equal(root.get("severity"), severity));
            }
            if (assetId != null) {
                predicates.add(builder.equal(root.get("asset").get("id"), assetId));
            }
            if (assignee != null && !assignee.isBlank()) {
                predicates.add(builder.equal(root.get("assignee"), assignee));
            }
            return builder.and(predicates.toArray(Predicate[]::new));
        };
    }

    // Flushing first makes the response carry the new updatedAt.
    private IncidentResponse flushAndMap(Incident incident) {
        incidentRepository.flush();
        return toResponse(incident);
    }

    private IncidentResponse toResponse(Incident incident) {
        // Reading only the id does not load the lazy asset, so listing stays free of N+1 queries.
        Long assetId = incident.getAsset() == null ? null : incident.getAsset().getId();
        return new IncidentResponse(incident.getId(), incident.getTitle(), incident.getDescription(),
                incident.getSeverity(), incident.getStatus(), incident.getAssignee(), assetId,
                incident.getCreatedAt(), incident.getUpdatedAt(), incident.getSlaDueDate(),
                incident.getResolvedAt(), incident.getClosedAt());
    }
}
