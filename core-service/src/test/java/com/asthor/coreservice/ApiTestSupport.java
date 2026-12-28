package com.asthor.coreservice;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;

/**
 * HTTP to PostgreSQL helpers. MockMvc is built by hand so these classes keep the same context cache key
 * as the other {@code *IT} classes, and therefore share their container.
 */
@SpringBootTest
@Import(PostgresTestConfiguration.class)
abstract class ApiTestSupport {

    static final String ASSETS = "/api/v1/assets";
    static final String INCIDENTS = "/api/v1/incidents";

    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Autowired
    private WebApplicationContext webContext;

    @Autowired
    JdbcTemplate jdbc;

    MockMvc mvc;

    @BeforeEach
    void setUpMockMvc() {
        mvc = MockMvcBuilders.webAppContextSetup(webContext).apply(springSecurity()).build();
    }

    MockHttpServletResponse send(MockHttpServletRequestBuilder request) {
        try {
            MockHttpServletResponse response = mvc.perform(request).andReturn().getResponse();
            response.setDefaultCharacterEncoding(StandardCharsets.UTF_8.name());
            return response;
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    MockHttpServletResponse get(String url) {
        return send(MockMvcRequestBuilders.get(url));
    }

    /** A {@code String} body is sent as is; anything else is serialized to JSON. */
    MockHttpServletResponse send(HttpMethod method, String url, Object body) {
        MockHttpServletRequestBuilder request = MockMvcRequestBuilders.request(method, url);
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON)
                    .content(body instanceof String raw ? raw : JSON.writeValueAsString(body));
        }
        return send(request);
    }

    MockHttpServletResponse post(String url, Object body) {
        return send(HttpMethod.POST, url, body);
    }

    MockHttpServletResponse put(String url, Object body) {
        return send(HttpMethod.PUT, url, body);
    }

    static <T> T read(MockHttpServletResponse response, String path) {
        try {
            return JsonPath.read(response.getContentAsString(), path);
        } catch (java.io.UnsupportedEncodingException ex) {
            throw new IllegalStateException(ex);
        }
    }

    static long longAt(MockHttpServletResponse response, String path) {
        return ((Number) read(response, path)).longValue();
    }

    static String body(MockHttpServletResponse response) {
        try {
            return response.getContentAsString();
        } catch (java.io.UnsupportedEncodingException ex) {
            throw new IllegalStateException(ex);
        }
    }

    static MockHttpServletResponse expect(MockHttpServletResponse response, int status) {
        assertThat(response.getStatus()).as("status, body: %s", body(response)).isEqualTo(status);
        return response;
    }

    /** RFC 9457 contract of plan.md; {@code errors} only goes with validation failures. */
    static void expectProblem(MockHttpServletResponse response, int status, String code, String instance) {
        expect(response, status);
        assertThat(response.getContentType()).startsWith(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        Map<String, Object> problem = read(response, "$");
        assertThat(problem)
                .containsEntry("type", "about:blank")
                .containsEntry("status", status)
                .containsEntry("code", code)
                .containsEntry("instance", instance)
                .containsKeys("title", "detail");
        assertThat(problem.containsKey("errors")).isEqualTo("VALIDATION_ERROR".equals(code));
    }

    static Map<String, Object> assetBody(String name) {
        Map<String, Object> body = new HashMap<>();
        body.put("name", name);
        body.put("type", "SERVER");
        body.put("status", "ACTIVE");
        return body;
    }

    static Map<String, Object> incidentBody(Long assetId) {
        Map<String, Object> body = new HashMap<>();
        body.put("title", "Test incident");
        body.put("severity", "HIGH");
        body.put("assetId", assetId);
        return body;
    }

    long newAsset() {
        return longAt(expect(post(ASSETS, assetBody("Test server")), 201), "$.id");
    }

    long newIncident(Long assetId) {
        return longAt(expect(post(INCIDENTS, incidentBody(assetId)), 201), "$.id");
    }

    MockHttpServletResponse changeStatus(long incidentId, String status) {
        return put(INCIDENTS + "/" + incidentId + "/status", Map.of("status", status));
    }

    MockHttpServletResponse assign(long incidentId, String assignee) {
        return put(INCIDENTS + "/" + incidentId + "/assignee", Map.of("assignee", assignee));
    }

    MockHttpServletResponse decommission(long assetId) {
        return post(ASSETS + "/" + assetId + "/decommission", null);
    }
}
