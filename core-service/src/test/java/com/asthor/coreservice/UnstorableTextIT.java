package com.asthor.coreservice;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;

/** A lone UTF-16 surrogate is valid JSON but has no UTF-8 form, so PostgreSQL cannot keep it. */
class UnstorableTextIT extends ApiTestSupport {

    @ParameterizedTest
    @ValueSource(strings = {"\\ud800", "\\udc00", "a\\ud800b"})
    void loneSurrogateIsRejected(String escaped) {
        int before = incidents();

        MockHttpServletResponse response = post(INCIDENTS,
                "{\"title\":\"" + escaped + "\",\"severity\":\"LOW\"}");

        expectProblem(response, 400, "VALIDATION_ERROR", INCIDENTS);
        assertThat(incidents()).isEqualTo(before);
    }

    @ParameterizedTest
    @ValueSource(strings = {"\\ud83d\\ude00", "ñandú"})
    void validUnicodeIsStoredAsReturned(String escaped) {
        MockHttpServletResponse response = post(INCIDENTS,
                "{\"title\":\"" + escaped + "\",\"severity\":\"LOW\"}");

        expect(response, 201);
        assertThat(jdbc.queryForObject("SELECT title FROM asthor.incidents WHERE id = ?", String.class,
                longAt(response, "$.id"))).isEqualTo(UnstorableTextIT.<String>read(response, "$.title"));
    }

    private int incidents() {
        return jdbc.queryForObject("SELECT count(*) FROM asthor.incidents", Integer.class);
    }
}
