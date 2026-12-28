package com.asthor.coreservice.exception;

import com.asthor.coreservice.domain.enums.IncidentStatus;
import org.springframework.http.HttpStatus;

public class InvalidStatusTransitionException extends ApiException {

    public InvalidStatusTransitionException(IncidentStatus from, IncidentStatus to) {
        super(HttpStatus.CONFLICT, "INVALID_STATUS_TRANSITION",
                "Cannot change status from " + from + " to " + to);
    }
}
