package com.asthor.apigateway;

import okhttp3.mockwebserver.Dispatcher;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.core.io.buffer.DefaultDataBufferFactory;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;
import reactor.core.publisher.Flux;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/** Browser-origin, Host and body size protection, with the default configuration of application.yml. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class GatewayProtectionIntegrationTest {

    private static final String DECOMMISSION = "/api/v1/assets/1/decommission";
    private static final String FOREIGN = "https://evil.example";
    private static final int LIMIT = 64 * 1024;

    private static MockWebServer core;

    @LocalServerPort
    private int port;

    private WebTestClient client;
    private int requestsBefore;

    @BeforeAll
    static void startCore() throws IOException {
        core = new MockWebServer();
        core.setDispatcher(new Dispatcher() {
            @Override
            public MockResponse dispatch(RecordedRequest request) {
                return new MockResponse().setResponseCode(200);
            }
        });
        core.start();
    }

    @AfterAll
    static void stopCore() throws IOException {
        core.shutdown();
    }

    @DynamicPropertySource
    static void coreUrl(DynamicPropertyRegistry registry) {
        registry.add("CORE_SERVICE_URL", () -> "http://localhost:" + core.getPort());
    }

    @BeforeEach
    void setUp() throws InterruptedException {
        client = WebTestClient.bindToServer().baseUrl("http://127.0.0.1:" + port).build();
        while (core.takeRequest(10, TimeUnit.MILLISECONDS) != null) {
            // Requests of previous tests.
        }
        requestsBefore = core.getRequestCount();
    }

    @ParameterizedTest
    @ValueSource(strings = {FOREIGN, "null", "http://127.0.0.1.evil.example"})
    void decommissionFromAnotherSiteIsRejected(String origin) {
        expectProblem(client.post().uri(DECOMMISSION).header("Origin", origin).exchange(),
                403, "FORBIDDEN_ORIGIN", DECOMMISSION, origin);
    }

    @ParameterizedTest
    @ValueSource(strings = {"POST", "PUT", "PATCH", "DELETE"})
    void everyUnsafeMethodIsRejected(String method) {
        expectProblem(client.method(HttpMethod.valueOf(method)).uri("/api/v1/assets/1")
                .header("Origin", FOREIGN).exchange(), 403, "FORBIDDEN_ORIGIN", "/api/v1/assets/1", FOREIGN);
    }

    // A browser may send this without preflight, as a "simple" request.
    @Test
    void postWithoutContentTypeFromAnotherSiteIsRejected() {
        expectProblem(client.post().uri(DECOMMISSION).header("Origin", FOREIGN)
                .header("Sec-Fetch-Site", "cross-site").exchange(), 403, "FORBIDDEN_ORIGIN", DECOMMISSION, FOREIGN);
    }

    @Test
    void crossSiteWithoutOriginIsRejected() {
        expectProblem(client.post().uri(DECOMMISSION).header("Sec-Fetch-Site", "cross-site").exchange(),
                403, "FORBIDDEN_ORIGIN", DECOMMISSION, "cross-site");
    }

    // curl and other non-browser clients send no Origin.
    @Test
    void decommissionWithoutOriginIsForwarded() throws InterruptedException {
        client.post().uri(DECOMMISSION).exchange().expectStatus().isOk();

        assertThat(core.takeRequest(5, TimeUnit.SECONDS).getPath()).isEqualTo(DECOMMISSION);
    }

    @Test
    void readFromAnotherSiteGetsNoCorsHeaders() {
        client.get().uri("/api/v1/assets").header("Origin", FOREIGN).exchange()
                .expectStatus().isOk()
                .expectHeader().doesNotExist("Access-Control-Allow-Origin")
                .expectHeader().doesNotExist("Access-Control-Allow-Credentials");
    }

    @ParameterizedTest
    @CsvSource({"GET,/api/v1/assets", "POST,/api/v1/assets/1/decommission", "GET,/actuator/health",
            "OPTIONS,/api/v1/assets"})
    void unknownHostIsRejectedForEveryMethod(String method, String path) {
        expectProblem(client.method(HttpMethod.valueOf(method)).uri(path)
                .header("Host", "rebound.evil.example:8080").exchange(),
                403, "INVALID_HOST", path, "rebound.evil.example");
    }

    @ParameterizedTest
    @ValueSource(strings = {"127.0.0.1", "127.0.0.1:8080", "localhost", "LOCALHOST:9999"})
    void knownHostsWithAnyPortAreAccepted(String host) {
        client.get().uri("/actuator/health").header("Host", host).exchange().expectStatus().isOk();
    }

    @Test
    void bodyUpToTheLimitIsForwardedUnchanged() throws InterruptedException {
        String body = "a".repeat(LIMIT);

        client.post().uri("/api/v1/incidents").bodyValue(body).exchange().expectStatus().isOk();

        assertThat(core.takeRequest(5, TimeUnit.SECONDS).getBody().readUtf8()).isEqualTo(body);
    }

    @Test
    void chunkedBodyUpToTheLimitIsForwardedUnchanged() throws InterruptedException {
        client.post().uri("/api/v1/incidents").contentType(MediaType.APPLICATION_JSON)
                .body(chunks(LIMIT), DataBuffer.class).exchange().expectStatus().isOk();

        RecordedRequest forwarded = core.takeRequest(5, TimeUnit.SECONDS);
        assertThat(forwarded.getBodySize()).isEqualTo(LIMIT);
    }

    @Test
    void oversizedBodyIsRejected() {
        expectProblem(client.post().uri("/api/v1/incidents").bodyValue("a".repeat(LIMIT + 1)).exchange(),
                413, "PAYLOAD_TOO_LARGE", "/api/v1/incidents", "aaaa");
    }

    @Test
    void oversizedChunkedBodyIsRejected() {
        expectProblem(client.post().uri("/api/v1/incidents").contentType(MediaType.APPLICATION_JSON)
                .body(chunks(LIMIT + 1), DataBuffer.class).exchange(),
                413, "PAYLOAD_TOO_LARGE", "/api/v1/incidents", "aaaa");
    }

    // No Content-Length: the client sends it with Transfer-Encoding: chunked.
    private static Flux<DataBuffer> chunks(int size) {
        int chunk = 1024;
        return Flux.range(0, (size + chunk - 1) / chunk)
                .map(i -> DefaultDataBufferFactory.sharedInstance
                        .wrap("a".repeat(Math.min(chunk, size - i * chunk)).getBytes()));
    }

    /** problem+json with a stable code, without the rejected value, and nothing reaches the core. */
    private void expectProblem(WebTestClient.ResponseSpec response, int status, String code, String instance,
            String rejected) {
        String body = response.expectStatus().isEqualTo(status)
                .expectHeader().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody(String.class).returnResult().getResponseBody();

        assertThat(body)
                .contains("\"type\":\"about:blank\"", "\"status\":" + status, "\"code\":\"" + code + "\"",
                        "\"instance\":\"" + instance + "\"", "\"title\":", "\"detail\":")
                .doesNotContain("null".equals(rejected) ? "\"null\"" : rejected);
        assertThat(core.getRequestCount()).isEqualTo(requestsBefore);
    }
}
