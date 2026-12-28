package com.asthor.coreservice;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * HU-08: codes of plan.md seen over HTTP against the real application. The 404 and 409 business codes are
 * asserted with the same contract in AssetApiIT, IncidentApiIT and ApiConcurrencyIT.
 */
@ExtendWith(OutputCaptureExtension.class)
class ErrorContractIT extends ApiTestSupport {

    @Test
    void validationErrorListsEveryInvalidField() {
        MockHttpServletResponse response = post(INCIDENTS, Map.of());

        expectProblem(response, 400, "VALIDATION_ERROR", INCIDENTS);
        assertThat(ErrorContractIT.<List<String>>read(response, "$.errors[*].field"))
                .containsExactlyInAnyOrder("title", "severity");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{", "", "null", "[]",
            "{\"title\":\"t\",\"severity\":\"URGENT\"}",
            "{\"title\":\"t\",\"severity\":1}",
            "{\"title\":\"t\",\"severity\":\"LOW\",\"assetId\":99999999999999999999}",
            "{\"title\":\"t\",\"severity\":\"LOW\",\"assetId\":\"abc\"}"})
    void malformedRequest(String json) {
        MockHttpServletResponse response = post(INCIDENTS, json);

        expectProblem(response, 400, "MALFORMED_REQUEST", INCIDENTS);
        assertNoInternals(response);
    }

    @Test
    void resourceNotFound() {
        expectProblem(get("/api/v1/unknown"), 404, "RESOURCE_NOT_FOUND", "/api/v1/unknown");
    }

    // There is no physical delete.
    @Test
    void methodNotAllowed() {
        String url = ASSETS + "/" + newAsset();

        expectProblem(send(HttpMethod.DELETE, url, null), 405, "METHOD_NOT_ALLOWED", url);
        expect(get(url), 200);
    }

    @Test
    void unsupportedMediaType() {
        expectProblem(send(MockMvcRequestBuilders.post(ASSETS).contentType(MediaType.TEXT_PLAIN).content("x")),
                415, "UNSUPPORTED_MEDIA_TYPE", ASSETS);
    }

    @Test
    void otherClientErrorsUseTheStatusName() {
        expectProblem(send(MockMvcRequestBuilders.get(ASSETS).accept(MediaType.APPLICATION_XML)),
                406, "NOT_ACCEPTABLE", ASSETS);
    }

    // A real database failure, provoked by a temporary trigger that only hits this title.
    @Test
    void internalErrorHidesDatabaseDetailsAndLogsThem(CapturedOutput output) {
        jdbc.execute("CREATE FUNCTION asthor.qa_fail() RETURNS trigger LANGUAGE plpgsql AS "
                + "$$ BEGIN RAISE EXCEPTION 'qa-secret-detail'; END $$");
        try {
            jdbc.execute("CREATE TRIGGER qa_fail BEFORE INSERT ON asthor.incidents FOR EACH ROW "
                    + "WHEN (NEW.title = 'qa-boom') EXECUTE FUNCTION asthor.qa_fail()");

            MockHttpServletResponse response = post(INCIDENTS, Map.of("title", "qa-boom", "severity", "LOW"));

            expectProblem(response, 500, "INTERNAL_ERROR", INCIDENTS);
            assertThat(ErrorContractIT.<String>read(response, "$.detail")).isEqualTo("Unexpected error");
            assertNoInternals(response);
            assertThat(output).contains("qa-secret-detail");
        } finally {
            jdbc.execute("DROP FUNCTION asthor.qa_fail() CASCADE");
        }
    }

    private static void assertNoInternals(MockHttpServletResponse response) {
        assertThat(body(response)).doesNotContainIgnoringCase("qa-secret", "exception", "com.asthor",
                "org.springframework", "org.postgresql", "tools.jackson", "hibernate", "insert into",
                "select ", "trigger", "asthor.");
    }
}
