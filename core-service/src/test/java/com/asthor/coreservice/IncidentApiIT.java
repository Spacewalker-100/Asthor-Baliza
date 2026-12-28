package com.asthor.coreservice;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.web.util.UriUtils;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** HU-04 to HU-07 and decisions D1 and D2, from HTTP down to PostgreSQL. */
class IncidentApiIT extends ApiTestSupport {

    @Test
    void hu04CreatesAnOpenIncidentAndIgnoresClientStatus() {
        Map<String, Object> request = incidentBody(newAsset());
        request.put("status", "CLOSED");

        MockHttpServletResponse created = expect(post(INCIDENTS, request), 201);

        String location = INCIDENTS + "/" + longAt(created, "$.id");
        assertThat(created.getHeader("Location")).isEqualTo(location);
        Map<String, Object> stored = read(expect(get(location), 200), "$");
        assertThat(stored)
                .containsEntry("status", "OPEN")
                .containsEntry("slaDueDate", null)
                .containsEntry("resolvedAt", null)
                .containsEntry("closedAt", null)
                .containsEntry("assignee", null);
    }

    @Test
    void hu04TheAssetIsOptional() {
        long id = newIncident(null);

        assertThat(IncidentApiIT.<Object>read(get(INCIDENTS + "/" + id), "$.assetId")).isNull();
    }

    @Test
    void hu03hu06hu07FullLifeCycleWithReopeningAndDecommission() {
        long assetId = newAsset();
        long id = newIncident(assetId);
        String url = INCIDENTS + "/" + id;
        String assetUrl = ASSETS + "/" + assetId;

        // D2: an OPEN incident blocks the decommission and the asset keeps its status.
        expectProblem(decommission(assetId), 409, "ASSET_HAS_ACTIVE_INCIDENTS", assetUrl + "/decommission");
        assertThat(IncidentApiIT.<String>read(get(assetUrl), "$.status")).isEqualTo("ACTIVE");

        expect(assign(id, "tester-one"), 200);
        expect(assign(id, "tester-two"), 200);
        assertThat(IncidentApiIT.<String>read(get(url), "$.status")).isEqualTo("OPEN");

        expect(changeStatus(id, "IN_PROGRESS"), 200);
        expectProblem(decommission(assetId), 409, "ASSET_HAS_ACTIVE_INCIDENTS", assetUrl + "/decommission");

        expectProblem(changeStatus(id, "CLOSED"), 409, "INVALID_STATUS_TRANSITION", url + "/status");
        assertThat(IncidentApiIT.<String>read(get(url), "$.status")).isEqualTo("IN_PROGRESS");

        expect(changeStatus(id, "RESOLVED"), 200);
        Instant firstResolution = Instant.parse(read(get(url), "$.resolvedAt"));
        expectProblem(assign(id, "tester-three"), 409, "INCIDENT_NOT_ASSIGNABLE", url + "/assignee");

        // D1: reopening clears the resolution and resolving again records a new one.
        expect(changeStatus(id, "IN_PROGRESS"), 200);
        assertThat(IncidentApiIT.<Object>read(get(url), "$.resolvedAt")).isNull();
        expect(changeStatus(id, "RESOLVED"), 200);
        assertThat(Instant.parse(read(get(url), "$.resolvedAt"))).isAfter(firstResolution);

        expect(changeStatus(id, "CLOSED"), 200);
        MockHttpServletResponse closed = expect(get(url), 200);
        assertThat(Instant.parse(read(closed, "$.closedAt")))
                .isAfterOrEqualTo(Instant.parse(read(closed, "$.resolvedAt")));
        assertThat(IncidentApiIT.<String>read(closed, "$.assignee")).isEqualTo("tester-two");

        expectProblem(changeStatus(id, "IN_PROGRESS"), 409, "INVALID_STATUS_TRANSITION", url + "/status");
        expectProblem(assign(id, "tester-three"), 409, "INCIDENT_NOT_ASSIGNABLE", url + "/assignee");
        assertThat(IncidentApiIT.<String>read(get(url), "$.status")).isEqualTo("CLOSED");

        // With no active incidents the asset can go; the incident history stays.
        expect(decommission(assetId), 200);
        assertThat(longAt(expect(get(url), 200), "$.assetId")).isEqualTo(assetId);
        expectProblem(post(INCIDENTS, incidentBody(assetId)), 409, "ASSET_DECOMMISSIONED", INCIDENTS);
    }

    @Test
    void hu07CannotReopenOnADecommissionedAssetButCanClose() {
        long assetId = newAsset();
        long id = newIncident(assetId);
        String url = INCIDENTS + "/" + id;
        expect(changeStatus(id, "IN_PROGRESS"), 200);
        expect(changeStatus(id, "RESOLVED"), 200);
        expect(decommission(assetId), 200);
        Map<String, Object> before = read(expect(get(url), 200), "$");

        expectProblem(changeStatus(id, "IN_PROGRESS"), 409, "ASSET_DECOMMISSIONED", url + "/status");

        assertThat(IncidentApiIT.<Map<String, Object>>read(get(url), "$")).isEqualTo(before);
        expect(changeStatus(id, "CLOSED"), 200);
        assertThat(IncidentApiIT.<String>read(get(url), "$.status")).isEqualTo("CLOSED");
    }

    @Test
    void hu05FiltersByStatusSeverityAssetAndUnicodeAssignee() {
        String owner = "José Ñandú 🚀 & Co, " + UUID.randomUUID();
        long assetId = newAsset();
        long match = newIncident(assetId);
        long otherStatus = newIncident(assetId);
        Map<String, Object> low = incidentBody(assetId);
        low.put("severity", "LOW");
        long otherSeverity = longAt(expect(post(INCIDENTS, low), 201), "$.id");
        for (long id : new long[] {match, otherStatus, otherSeverity}) {
            expect(assign(id, owner), 200);
        }
        expect(changeStatus(otherStatus, "IN_PROGRESS"), 200);

        String filters = "?assignee=" + UriUtils.encodeQueryParam(owner, StandardCharsets.UTF_8);
        MockHttpServletResponse all = expect(get(URI.create(INCIDENTS + filters)), 200);
        MockHttpServletResponse filtered = expect(get(URI.create(
                INCIDENTS + filters + "&status=OPEN&severity=HIGH&assetId=" + assetId)), 200);

        assertThat(ids(all)).containsExactly(otherSeverity, otherStatus, match);
        assertThat(ids(filtered)).containsExactly(match);
    }

    @ParameterizedTest
    @CsvSource({"assetId=-1", "assetId=9223372036854775807", "page=21474836&size=100"})
    void hu05ReturnsAnEmptyPageForValuesWithoutMatches(String query) {
        newIncident(null);

        assertThat(ids(expect(get(INCIDENTS + "?" + query), 200))).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"size=101", "size=0", "page=-1", "page=21474837", "status=UNKNOWN", "severity=1x",
            "assetId=9223372036854775808", "sort=severity,desc", "sort=createdAt"})
    void hu05RejectsInvalidParameters(String query) {
        expectProblem(get(INCIDENTS + "?" + query), 400, "VALIDATION_ERROR", INCIDENTS);
    }

    @Test
    void hu04hu06StoreMaximumLengthsAndEmojis() {
        String title = "é".repeat(255);
        String description = "🚀".repeat(2500);
        String assignee = "ñ".repeat(100);
        Map<String, Object> request = incidentBody(null);
        request.put("title", title);
        request.put("description", description);

        long id = longAt(expect(post(INCIDENTS, request), 201), "$.id");
        expect(assign(id, assignee), 200);

        MockHttpServletResponse stored = expect(get(INCIDENTS + "/" + id), 200);
        assertThat(IncidentApiIT.<String>read(stored, "$.title")).isEqualTo(title);
        assertThat(IncidentApiIT.<String>read(stored, "$.description")).isEqualTo(description);
        assertThat(IncidentApiIT.<String>read(stored, "$.assignee")).isEqualTo(assignee);
    }

    @ParameterizedTest
    @CsvSource({"title, 256", "description, 5001"})
    void hu04RejectsValuesOverTheMaximumLength(String field, int length) {
        Map<String, Object> request = incidentBody(null);
        request.put(field, "x".repeat(length));

        MockHttpServletResponse response = post(INCIDENTS, request);

        expectProblem(response, 400, "VALIDATION_ERROR", INCIDENTS);
        assertThat(IncidentApiIT.<List<String>>read(response, "$.errors[*].field")).containsExactly(field);
    }

    @Test
    void hu06RejectsAssigneeOverTheMaximumLength() {
        long id = newIncident(null);

        expectProblem(assign(id, "x".repeat(101)), 400, "VALIDATION_ERROR", INCIDENTS + "/" + id + "/assignee");
    }

    @ParameterizedTest
    @ValueSource(strings = {"title", "description"})
    void hu08RejectsNulCharacterWhenCreating(String field) {
        Map<String, Object> request = incidentBody(null);
        request.put(field, "a\u0000b");

        expect(post(INCIDENTS, request), 400);
    }

    @Test
    void hu08RejectsNulCharacterWhenAssigning() {
        expect(assign(newIncident(null), "a\u0000b"), 400);
    }

    @Test
    void hu08NulCharacterInAFilterIsNotAServerError() {
        MockHttpServletResponse response = get(URI.create(INCIDENTS + "?assignee=a%00b"));

        assertThat(response.getStatus()).as("body: %s", body(response)).isLessThan(500);
    }

    // A fractional id must not be truncated into a link to a different asset.
    @Test
    void hu04RejectsAFractionalAssetId() {
        long assetId = newAsset();

        expect(post(INCIDENTS, "{\"title\":\"Test incident\",\"severity\":\"LOW\",\"assetId\":"
                + assetId + ".9}"), 400);
    }

    @ParameterizedTest
    @ValueSource(strings = {"-1", "0", "9223372036854775807"})
    void hu04UnknownAssetIdIsNotFound(String assetId) {
        expectProblem(post(INCIDENTS, "{\"title\":\"Test incident\",\"severity\":\"LOW\",\"assetId\":"
                + assetId + "}"), 404, "ASSET_NOT_FOUND", INCIDENTS);
    }

    @ParameterizedTest
    @ValueSource(strings = {"-1", "0", "9223372036854775807"})
    void hu07UnknownIncidentIdsAreNotFound(String id) {
        String url = INCIDENTS + "/" + id;

        expectProblem(get(url), 404, "INCIDENT_NOT_FOUND", url);
        expectProblem(put(url + "/status", Map.of("status", "IN_PROGRESS")), 404, "INCIDENT_NOT_FOUND",
                url + "/status");
        expectProblem(put(url + "/assignee", Map.of("assignee", "tester")), 404, "INCIDENT_NOT_FOUND",
                url + "/assignee");
    }

    private MockHttpServletResponse get(URI uri) {
        return send(MockMvcRequestBuilders.get(uri));
    }

    private static List<Long> ids(MockHttpServletResponse page) {
        return IncidentApiIT.<List<Number>>read(page, "$.content[*].id").stream().map(Number::longValue).toList();
    }
}
