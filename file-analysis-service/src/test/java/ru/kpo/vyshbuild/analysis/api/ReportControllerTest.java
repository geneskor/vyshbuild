package ru.kpo.vyshbuild.analysis.api;

import com.jayway.jsonpath.JsonPath;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ReportControllerTest {
    private static final UUID VALID = UUID.randomUUID();
    private static final UUID EMPTY = UUID.randomUUID();
    private static final UUID UNAVAILABLE = UUID.randomUUID();

    private static final HttpServer STORE = startStore();

    @TempDir
    static Path directory;

    @Value("${local.server.port}")
    int port;

    private final HttpClient client = HttpClient.newHttpClient();

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("vyshbuild.reports.directory", () -> directory.toString());
        registry.add("vyshbuild.storing.base-url",
            () -> "http://127.0.0.1:" + STORE.getAddress().getPort());
    }

    @AfterAll
    static void stopStore() {
        STORE.stop(0);
    }

    @Test
    void createsAndReadsSuccessfulReport() throws Exception {
        UUID submissionId = UUID.randomUUID();

        var response = post(submissionId, VALID, "Student", "HW-1");

        assertEquals(201, response.statusCode());
        assertEquals("PASSED", (String) JsonPath.read(response.body(), "$.status"));
        assertEquals(Boolean.TRUE, (Boolean) JsonPath.read(response.body(), "$.successful"));

        var loaded = get("/reports/" + submissionId);

        assertEquals(200, loaded.statusCode());
        assertEquals(submissionId.toString(),
            (String) JsonPath.read(loaded.body(), "$.submissionId"));

        var summary = get("/assignments/HW-1/reports");

        assertEquals(200, summary.statusCode());
        assertEquals(1, count(summary.body(), "$.total"));
        assertEquals(1, count(summary.body(), "$.passed"));
        assertEquals(0, count(summary.body(), "$.failed"));

        var empty = get("/assignments/UNKNOWN/reports");

        assertEquals(200, empty.statusCode());
        assertEquals(0, count(empty.body(), "$.total"));
    }

    @Test
    void savesFailedBuildAsReport() throws Exception {
        UUID submissionId = UUID.randomUUID();

        var response = post(submissionId, EMPTY, "Student", "HW-FAIL");

        assertEquals(201, response.statusCode());
        assertEquals("FAILED", (String) JsonPath.read(response.body(), "$.status"));
        assertEquals(Boolean.FALSE,
            (Boolean) JsonPath.read(response.body(), "$.successful"));
        assertEquals(200, get("/reports/" + submissionId).statusCode());

        var summary = get("/assignments/HW-FAIL/reports");
        assertEquals(1, count(summary.body(), "$.failed"));
    }

    @Test
    void rejectsBlankStudent() throws Exception {
        UUID submissionId = UUID.randomUUID();

        assertEquals(400, post(submissionId, VALID, " ", "HW-2").statusCode());
        assertEquals(404, get("/reports/" + submissionId).statusCode());
    }

    @Test
    void returnsNotFoundForUnknownReport() throws Exception {
        assertEquals(404, get("/reports/" + UUID.randomUUID()).statusCode());
    }

    @Test
    void returnsNotFoundForMissingArtifact() throws Exception {
        UUID submissionId = UUID.randomUUID();
        var response = post(submissionId, UUID.randomUUID(), "Student", "HW-3");

        assertEquals(404, response.statusCode());
        assertTrue(response.body().contains("Artifact not found"));
        assertEquals(404, get("/reports/" + submissionId).statusCode());
    }

    @Test
    void handlesUnavailableStoringService() throws Exception {
        UUID submissionId = UUID.randomUUID();
        var response = post(submissionId, UNAVAILABLE, "Student", "HW-4");

        assertEquals(503, response.statusCode());
        assertTrue(response.body().contains("Storing Service is unavailable"));
        assertEquals(404, get("/reports/" + submissionId).statusCode());
    }

    private HttpResponse<String> post(
            UUID submissionId, UUID artifactId, String student, String assignmentId)
            throws Exception {
        String body = """
            {
                "submissionId": "%s",
                "artifactId": "%s",
                "student": "%s",
                "assignmentId": "%s",
                "submittedAt": "2026-01-01T10:00:00Z"
            }
            """.formatted(submissionId, artifactId, student, assignmentId);

        var request = HttpRequest.newBuilder(uri("/reports"))
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body))
            .build();

        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> get(String path) throws Exception {
        return client.send(
            HttpRequest.newBuilder(uri(path)).GET().build(),
            HttpResponse.BodyHandlers.ofString()
        );
    }

    private URI uri(String path) {
        return URI.create("http://localhost:" + port + "/internal" + path);
    }

    private int count(String json, String path) {
        Number number = JsonPath.read(json, path);
        return number.intValue();
    }

    private static HttpServer startStore() {
        try {
            var server = HttpServer.create(
                new InetSocketAddress("127.0.0.1", 0), 0
            );

            server.createContext("/internal/artifacts/", exchange -> {
                try {
                    String path = exchange.getRequestURI().getPath();

                    if (path.endsWith(UNAVAILABLE.toString())) {
                        exchange.sendResponseHeaders(503, -1);
                    } else if (path.endsWith(VALID.toString())
                            || path.endsWith(EMPTY.toString())) {
                        exchange.getResponseHeaders().set(
                            "Content-Disposition", "attachment; filename=\"Main.java\""
                        );

                        exchange.getResponseHeaders().set(
                            "Content-Type", "application/octet-stream"
                        );

                        if (path.endsWith(EMPTY.toString())) {
                            exchange.sendResponseHeaders(200, -1);
                        } else {
                            byte[] content = "public class Main {}"
                                .getBytes(StandardCharsets.UTF_8);

                            exchange.sendResponseHeaders(200, content.length);
                            exchange.getResponseBody().write(content);
                        }
                    } else {
                        exchange.sendResponseHeaders(404, -1);
                    }
                } finally {
                    exchange.close();
                }
            });

            server.start();
            return server;
        } catch (IOException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
