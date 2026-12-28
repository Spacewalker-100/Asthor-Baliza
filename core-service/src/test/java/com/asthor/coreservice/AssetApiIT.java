package com.asthor.coreservice;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletResponse;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** HU-01, HU-02 and HU-03 from HTTP down to PostgreSQL. */
class AssetApiIT extends ApiTestSupport {

    @Test
    void hu01ListsStoredAssetsByPage() {
        long before = longAt(expect(get(ASSETS), 200), "$.totalElements");
        for (int i = 0; i < 25; i++) {
            newAsset();
        }

        MockHttpServletResponse page = expect(get(ASSETS + "?page=0&size=20"), 200);

        assertThat(longAt(page, "$.totalElements")).isEqualTo(before + 25);
        assertThat(longAt(page, "$.totalPages")).isEqualTo((before + 25 + 19) / 20);
        assertThat(AssetApiIT.<List<Integer>>read(page, "$.content[*].id")).hasSize(20).isSorted().doesNotHaveDuplicates();
    }

    @ParameterizedTest
    @CsvSource({"size=1", "size=100", "page=21474836&size=100"})
    void hu01AcceptsExtremePageParameters(String query) {
        newAsset();

        MockHttpServletResponse page = expect(get(ASSETS + "?" + query), 200);

        assertThat(AssetApiIT.<List<Object>>read(page, "$.content").size()).isLessThanOrEqualTo(100);
    }

    @ParameterizedTest
    @ValueSource(strings = {"size=0", "size=101", "page=-1", "page=21474837", "page=2147483648", "size=abc"})
    void hu01RejectsPageParametersOutOfRange(String query) {
        expectProblem(get(ASSETS + "?" + query), 400, "VALIDATION_ERROR", ASSETS);
    }

    @Test
    void hu01hu02hu03AssetLifeCycle() {
        MockHttpServletResponse created = expect(post(ASSETS, assetBody("Lifecycle server")), 201);
        String url = ASSETS + "/" + longAt(created, "$.id");
        Instant createdAt = Instant.parse(read(expect(get(url), 200), "$.createdAt"));
        Instant firstUpdatedAt = Instant.parse(read(get(url), "$.updatedAt"));

        Map<String, Object> changes = assetBody("Renamed server");
        changes.put("type", "DATABASE");
        changes.put("status", "UNDER_MAINTENANCE");
        changes.put("ipAddress", "192.0.2.10");
        expect(put(url, changes), 200);

        MockHttpServletResponse stored = expect(get(url), 200);
        assertThat(AssetApiIT.<Map<String, Object>>read(stored, "$")).containsAllEntriesOf(changes);
        assertThat(Instant.parse(read(stored, "$.createdAt"))).isEqualTo(createdAt);
        assertThat(Instant.parse(read(stored, "$.updatedAt"))).isAfter(firstUpdatedAt);

        assertThat(AssetApiIT.<String>read(expect(decommission(longAt(created, "$.id")), 200), "$.status"))
                .isEqualTo("DECOMMISSIONED");
        // No physical delete: the row is still readable, and no further write is accepted.
        assertThat(AssetApiIT.<String>read(expect(get(url), 200), "$.status")).isEqualTo("DECOMMISSIONED");
        expectProblem(put(url, assetBody("Back again")), 409, "ASSET_DECOMMISSIONED", url);
        expectProblem(decommission(longAt(created, "$.id")), 409, "ASSET_DECOMMISSIONED", url + "/decommission");
        assertThat(AssetApiIT.<String>read(get(url), "$.name")).isEqualTo("Renamed server");
    }

    @Test
    void hu02StoresMaximumLengthsAndUnicode() {
        String name = "Ñandú 中文 🚀 ".repeat(30).substring(0, 14) + "é".repeat(241);
        Map<String, Object> request = assetBody(name);
        request.put("ipAddress", "中".repeat(255));
        assertThat(name).hasSize(255);

        long id = longAt(expect(post(ASSETS, request), 201), "$.id");

        MockHttpServletResponse stored = expect(get(ASSETS + "/" + id), 200);
        assertThat(AssetApiIT.<String>read(stored, "$.name")).isEqualTo(name);
        assertThat(AssetApiIT.<String>read(stored, "$.ipAddress")).isEqualTo("中".repeat(255));
    }

    @ParameterizedTest
    @CsvSource({"name, 256", "ipAddress, 256"})
    void hu02RejectsValuesOverTheMaximumLength(String field, int length) {
        Map<String, Object> request = assetBody("Test server");
        request.put(field, "x".repeat(length));

        MockHttpServletResponse response = post(ASSETS, request);

        expectProblem(response, 400, "VALIDATION_ERROR", ASSETS);
        assertThat(AssetApiIT.<List<String>>read(response, "$.errors[*].field")).containsExactly(field);
    }

    // PostgreSQL text cannot hold U+0000: it is a client error, not a server failure.
    @ParameterizedTest
    @ValueSource(strings = {"name", "ipAddress"})
    void hu08RejectsNulCharacterWhenCreating(String field) {
        Map<String, Object> request = assetBody("Test server");
        request.put(field, "a\u0000b");

        expect(post(ASSETS, request), 400);
    }

    @ParameterizedTest
    @ValueSource(strings = {"name", "ipAddress"})
    void hu08RejectsNulCharacterWhenEditing(String field) {
        String url = ASSETS + "/" + newAsset();
        Map<String, Object> request = assetBody("Test server");
        request.put(field, "a\u0000b");

        expect(put(url, request), 400);
    }

    @ParameterizedTest
    @ValueSource(strings = {"-1", "0", "9223372036854775807"})
    void hu01UnknownIdsAreNotFound(String id) {
        String url = ASSETS + "/" + id;

        expectProblem(get(url), 404, "ASSET_NOT_FOUND", url);
        expectProblem(put(url, assetBody("Test server")), 404, "ASSET_NOT_FOUND", url);
        expectProblem(post(url + "/decommission", null), 404, "ASSET_NOT_FOUND", url + "/decommission");
    }

    @Test
    void hu01IdOutOfRangeIsAValidationError() {
        String url = ASSETS + "/9223372036854775808";

        expectProblem(get(url), 400, "VALIDATION_ERROR", url);
    }
}
