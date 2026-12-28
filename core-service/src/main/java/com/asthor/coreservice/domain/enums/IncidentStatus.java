package com.asthor.coreservice.domain.enums;

public enum IncidentStatus {
    OPEN,
    IN_PROGRESS,
    RESOLVED,
    CLOSED;

    public boolean canTransitionTo(IncidentStatus target) {
        return switch (this) {
            case OPEN -> target == IN_PROGRESS;
            case IN_PROGRESS -> target == RESOLVED;
            case RESOLVED -> target == IN_PROGRESS || target == CLOSED;
            case CLOSED -> false;
        };
    }

    /** Only incidents still being worked on can get an assignee. */
    public boolean isAssignable() {
        return this == OPEN || this == IN_PROGRESS;
    }
}
