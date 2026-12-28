package com.asthor.coreservice.exception;

import com.asthor.coreservice.domain.enums.IncidentStatus;
import org.springframework.http.HttpStatus;

public class IncidentNotAssignableException extends ApiException {

    public IncidentNotAssignableException(Long id, IncidentStatus status) {
        super(HttpStatus.CONFLICT, "INCIDENT_NOT_ASSIGNABLE",
                "Incident " + id + " cannot be assigned while " + status);
    }
}
