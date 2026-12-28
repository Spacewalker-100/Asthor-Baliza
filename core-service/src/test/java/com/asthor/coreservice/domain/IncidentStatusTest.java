package com.asthor.coreservice.domain;

import com.asthor.coreservice.domain.enums.IncidentStatus;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class IncidentStatusTest {

    // The 16 combinations of the transition table in plan.md.
    @ParameterizedTest
    @CsvSource({
            "OPEN, OPEN, false", "OPEN, IN_PROGRESS, true", "OPEN, RESOLVED, false", "OPEN, CLOSED, false",
            "IN_PROGRESS, OPEN, false", "IN_PROGRESS, IN_PROGRESS, false", "IN_PROGRESS, RESOLVED, true",
            "IN_PROGRESS, CLOSED, false",
            "RESOLVED, OPEN, false", "RESOLVED, IN_PROGRESS, true", "RESOLVED, RESOLVED, false",
            "RESOLVED, CLOSED, true",
            "CLOSED, OPEN, false", "CLOSED, IN_PROGRESS, false", "CLOSED, RESOLVED, false", "CLOSED, CLOSED, false"
    })
    void followsTheTransitionTable(IncidentStatus from, IncidentStatus to, boolean allowed) {
        assertThat(from.canTransitionTo(to)).isEqualTo(allowed);
    }
}
