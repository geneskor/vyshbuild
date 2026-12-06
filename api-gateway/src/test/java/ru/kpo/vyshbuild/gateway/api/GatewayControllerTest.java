package ru.kpo.vyshbuild.gateway.api;

import com.jayway.jsonpath.JsonPath;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class GatewayControllerTest {
    private static final UUID ARTIFACT_ID = UUID.randomUUID();
    private static final UUID SUBMISSION_ID = UUID.randomUUID();

    private static final AtomicInteger STORE_STATUS = new AtomicInteger(201);
    private static final AtomicInteger ANALYSIS_STATUS = new AtomicInteger(201);
    private static final AtomicBoolean PASSED = new AtomicBoolean(true);

    private static final AtomicReference<String> STORE_REQUEST =
        new AtomicReference<>();

    private static final AtomicReference<String> ANALYSIS_REQUEST =
        new AtomicReference<>();

    private static final HttpServer STORE = startStore();
    private static final HttpServer ANALYSIS = startAnalysis();

    @Value("${local.server.port}")
    int port;

    private final HttpClient client = HttpClient.newHttpClient();

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("vyshbuild.storing.base-url",
            () -> "http://127.0.0.1:" + STORE.getAddress().getPort());

        registry.add("vyshbuild.analysis.base-url",
            () -> "http://127.0.0.1:" + ANALYSIS.getAddress().getPort());
    }

    @BeforeEach
    void reset() {
        STORE_STATUS.set(201);
        ANALYSIS_STATUS.set(201);
        PASSED.set(true);
        STORE_REQUEST.set(null);
        ANALYSIS_REQUEST.set(null);
    }

    @AfterAll
    static void stopServers() {
        STORE.stop(0);
        ANALYSIS.stop(0);
    }

    @Test
    void submitsArtifactAndRunsAnalysis() throws Exception {
        var response = submit("Student", "HW-1");

        assertEquals(201, response.statusCode());
        assertEquals("PASSED",
            (String) JsonPath.read(response.body(), "$.status"));

        assertTrue(STORE_REQUEST.get().contains("Main.java"));
        assertTrue(STORE_REQUEST.get().contains("public class Main {}"));
        assertTrue(STORE_REQUEST.get().contains("Student"));
        assertTrue(STORE_REQUEST.get().contains("HW-1"));

        assertEquals(ARTIFACT_ID.toString(),
            (String) JsonPath.read(ANALYSIS_REQUEST.get(), "$.artifactId"));

        assertEquals(SUBMISSION_ID.toString(),
            (String) JsonPath.read(ANALYSIS_REQUEST.get(), "$.submissionId"));
    }

    @Test
    void returnsFailedBuildAsSuccessfulHttpOperation() throws Exception {
        PASSED.set(false);

        var response = submit("Student", "HW-1");

        assertEquals(201, response.statusCode());
        assertEquals("FAILED",
            (String) JsonPath.read(response.body(), "$.status"));

        assertEquals(Boolean.FALSE,
            (Boolean) JsonPath.read(response.body(), "$.successful"));
    }

    @Test
    void doesNotAnalyzeWhenStoringIsUnavailable() throws Exception {
        STORE_STATUS.set(503);

        var response = submit("Student", "HW-1");

        assertEquals(503, response.statusCode());
        assertTrue(response.body().contains("File Storing Service is unavailable"));
        assertNull(ANALYSIS_REQUEST.get());
    }

    @Test
    void preservesSubmissionIdentifiersWhenAnalysisIsUnavailable()
            throws Exception {
        ANALYSIS_STATUS.set(503);

        var response = submit("Student", "HW-1");

        assertEquals(503, response.statusCode());

        assertEquals(Boolean.TRUE,
            (Boolean) JsonPath.read(response.body(), "$.artifactStored"));

        assertEquals(SUBMISSION_ID.toString(),
            (String) JsonPath.read(response.body(), "$.submissionId"));

        assertEquals(ARTIFACT_ID.toString(),
            (String) JsonPath.read(response.body(), "$.artifactId"));
    }

    @Test
    void returnsReportAndAssignmentSummary() throws Exception {
        var report = get("/submissions/" + SUBMISSION_ID + "/report");

        assertEquals(200, report.statusCode());

        var summary = get("/assignments/HW-1/reports");

        assertEquals(200, summary.statusCode());

        Number total = JsonPath.read(summary.body(), "$.total");
        assertEquals(1, total.intValue());
    }

    @Test
    void returnsNotFoundForUnknownReport() throws Exception {
        assertEquals(404,
            get("/submissions/" + UUID.randomUUID() + "/report").statusCode());
    }

    @Test
    void rejectsBlankMetadataBeforeCallingServices() throws Exception {
        assertEquals(400, submit(" ", "HW-1").statusCode());
        assertEquals(400, submit("Student", " ").statusCode());
        assertNull(STORE_REQUEST.get());
        assertNull(ANALYSIS_REQUEST.get());
    }

    @Test
    void servesReportPage() throws Exception {
        var response = get("/");

        assertEquals(200, response.statusCode());
        assertTrue(response.body().contains("assignment-form"));
        assertTrue(response.body().contains("/assignments/"));
    }

    private HttpResponse<String> submit(String student, String assignmentId)
            throws Exception {
        String boundary = UUID.randomUUID().toString();

        String body = "--" + boundary + "\r\n"
            + "Content-Disposition: form-data; name=\"student\"\r\n\r\n"
            + student + "\r\n"
            + "--" + boundary + "\r\n"
            + "Content-Disposition: form-data; name=\"assignmentId\"\r\n\r\n"
            + assignmentId + "\r\n"
            + "--" + boundary + "\r\n"
            + "Content-Disposition: form-data; name=\"file\"; filename=\"Main.java\"\r\n"
            + "Content-Type: application/octet-stream\r\n\r\n"
            + "public class Main {}\r\n"
            + "--" + boundary + "--\r\n";

        var request = HttpRequest.newBuilder(uri("/submissions"))
            .header("Content-Type", "multipart/form-data; boundary=" + boundary)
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
        return URI.create("http://localhost:" + port + path);
    }

    private static HttpServer startStore() {
        try {
            var server = HttpServer.create(
                new InetSocketAddress("127.0.0.1", 0), 0
            );

            server.createContext("/internal/artifacts", exchange -> {
                STORE_REQUEST.set(new String(
                    exchange.getRequestBody().readAllBytes(),
                    StandardCharsets.UTF_8
                ));

                int status = STORE_STATUS.get();

                if (status != 201) {
                    send(exchange, status, "{}");
                    return;
                }

                send(exchange, 201, """
                    {
                        "artifactId": "%s",
                        "fileName": "Main.java",
                        "size": 20,
                        "submissionId": "%s",
                        "student": "Student",
                        "assignmentId": "HW-1",
                        "submittedAt": "2026-01-01T10:00:00Z"
                    }
                    """.formatted(ARTIFACT_ID, SUBMISSION_ID));
            });

            server.start();
            return server;
        } catch (IOException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static HttpServer startAnalysis() {
        try {
            var server = HttpServer.create(
                new InetSocketAddress("127.0.0.1", 0), 0
            );

            server.createContext("/internal/reports", exchange -> {
                if (exchange.getRequestMethod().equals("POST")) {
                    ANALYSIS_REQUEST.set(new String(
                        exchange.getRequestBody().readAllBytes(),
                        StandardCharsets.UTF_8
                    ));

                    int status = ANALYSIS_STATUS.get();

                    if (STORE_REQUEST.get() == null) {
                        send(exchange, 500, "{}");
                        return;
                    }

                    send(exchange, status, status == 201 ? reportJson() : "{}");
                } else if (exchange.getRequestURI().getPath()
                        .equals("/internal/reports/" + SUBMISSION_ID)) {
                    send(exchange, 200, reportJson());
                } else {
                    send(exchange, 404, "{}");
                }
            });

            server.createContext("/internal/assignments/HW-1/reports", exchange ->
                send(exchange, 200, """
                    {
                        "assignmentId": "HW-1",
                        "total": 1,
                        "passed": 1,
                        "failed": 0,
                        "reports": [%s]
                    }
                    """.formatted(reportJson()))
            );

            server.start();
            return server;
        } catch (IOException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static String reportJson() {
        return """
            {
                "submissionId": "%s",
                "artifactId": "%s",
                "student": "Student",
                "assignmentId": "HW-1",
                "submittedAt": "2026-01-01T10:00:00Z",
                "analyzedAt": "2026-01-01T10:00:01Z",
                "status": "%s",
                "successful": %s,
                "details": ["Build analysis completed"]
            }
            """.formatted(
                SUBMISSION_ID, ARTIFACT_ID,
                PASSED.get() ? "PASSED" : "FAILED",
                PASSED.get()
            );
    }

    private static void send(HttpExchange exchange, int status, String body)
            throws IOException {
        byte[] content = body.getBytes(StandardCharsets.UTF_8);

        try {
            exchange.getResponseHeaders().set(
                "Content-Type", "application/json"
            );

            exchange.sendResponseHeaders(status, content.length);
            exchange.getResponseBody().write(content);
        } finally {
            exchange.close();
        }
    }
}
