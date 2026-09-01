package com.asthor.apigateway;

import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
public class GatewayRoutingIntegrationTest {

    private static MockWebServer mockCoreService;

    @LocalServerPort
    private int port;

    private WebTestClient webTestClient;

    @BeforeAll
    static void setUpServer() throws IOException {
        mockCoreService = new MockWebServer();
        mockCoreService.start();
    }

    @AfterAll
    static void tearDownServer() throws IOException {
        if (mockCoreService != null) {
            mockCoreService.shutdown();
        }
    }

    @BeforeEach
    void setUpClient() {
        this.webTestClient = WebTestClient.bindToServer()
                .baseUrl("http://localhost:" + port)
                .build();
    }

    @DynamicPropertySource
    static void dynamicProperties(DynamicPropertyRegistry registry) {
        String mockUri = "http://localhost:" + mockCoreService.getPort();
        registry.add("spring.cloud.gateway.routes[0].id", () -> "core-assets-route");
        registry.add("spring.cloud.gateway.routes[0].uri", () -> mockUri);
        registry.add("spring.cloud.gateway.routes[0].predicates[0]", () -> "Path=/api/v1/assets/**");

        registry.add("spring.cloud.gateway.routes[1].id", () -> "core-incidents-route");
        registry.add("spring.cloud.gateway.routes[1].uri", () -> mockUri);
        registry.add("spring.cloud.gateway.routes[1].predicates[0]", () -> "Path=/api/v1/incidents/**");
    }

    @Test
    void testAssetsRouteForwardsToCoreService() throws InterruptedException {
        String mockResponseBody = "[{\"id\":1,\"name\":\"Main Database\",\"status\":\"ACTIVE\"}]";
        mockCoreService.enqueue(new MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(mockResponseBody));

        webTestClient.get()
                .uri("/api/v1/assets/1")
                .header("Origin", "http://frontend.asthor.local")
                .exchange()
                .expectStatus().isOk()
                .expectHeader().valueEquals("Access-Control-Allow-Origin", "*")
                .expectBody()
                .json(mockResponseBody);

        RecordedRequest recordedRequest = mockCoreService.takeRequest();
        assertEquals("GET", recordedRequest.getMethod());
        assertEquals("/api/v1/assets/1", recordedRequest.getPath());
    }

    @Test
    void testIncidentsRouteForwardsToCoreService() throws InterruptedException {
        String requestBody = "{\"title\":\"Server High CPU\",\"severity\":\"HIGH\"}";
        String responseBody = "{\"id\":101,\"title\":\"Server High CPU\",\"status\":\"OPEN\"}";

        mockCoreService.enqueue(new MockResponse()
                .setResponseCode(201)
                .setHeader("Content-Type", "application/json")
                .setBody(responseBody));

        webTestClient.post()
                .uri("/api/v1/incidents")
                .header("Origin", "http://frontend.asthor.local")
                .header("Content-Type", "application/json")
                .bodyValue(requestBody)
                .exchange()
                .expectStatus().isCreated()
                .expectHeader().valueEquals("Access-Control-Allow-Origin", "*")
                .expectBody()
                .json(responseBody);

        RecordedRequest recordedRequest = mockCoreService.takeRequest();
        assertEquals("POST", recordedRequest.getMethod());
        assertEquals("/api/v1/incidents", recordedRequest.getPath());
        assertNotNull(recordedRequest.getBody());
    }

    @Test
    void testActuatorHealthDirectOnGateway() {
        webTestClient.get()
                .uri("/actuator/health")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.status").isEqualTo("UP");
    }
}
