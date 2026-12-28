package com.asthor.coreservice.exception;

import org.springframework.http.HttpStatus;

public class IncidentNotFoundException extends ApiException {

    public IncidentNotFoundException(Long id) {
        super(HttpStatus.NOT_FOUND, "INCIDENT_NOT_FOUND", "Incident " + id + " not found");
    }
}
