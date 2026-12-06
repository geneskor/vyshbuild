package ru.kpo.vyshbuild.storing;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ArtifactControllerTest {
    @TempDir
    static Path directory;

    @Value("${local.server.port}")
    int port;

    private final HttpClient client = HttpClient.newHttpClient();

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("vyshbuild.storage.directory", () -> directory.toString());
    }

    @Test
    void uploadsAndDownloadsArtifact() throws Exception {
        byte[] content = {1, 2, 3, 4};
        var response = upload("Main.java", content);

        assertEquals(201, response.statusCode());

        String submissionId = JsonPath.read(response.body(), "$.submissionId");
        assertNotNull(UUID.fromString(submissionId));
        assertEquals("Student", (String) JsonPath.read(response.body(), "$.student"));
        assertEquals("HW-1", (String) JsonPath.read(response.body(), "$.assignmentId"));
        assertNotNull((Object) JsonPath.read(response.body(), "$.submittedAt"));

        assertEquals("Main.java", (String) JsonPath.read(response.body(), "$.fileName"));

        Number size = JsonPath.read(response.body(), "$.size");
        assertEquals(4L, size.longValue());

        String artifactId = JsonPath.read(response.body(), "$.artifactId");

        var downloaded = client.send(
            HttpRequest.newBuilder(uri("/" + artifactId)).GET().build(),
            HttpResponse.BodyHandlers.ofByteArray()
        );

        assertEquals(200, downloaded.statusCode());
        assertArrayEquals(content, downloaded.body());
    }

    @Test
    void uploadsEmptyArtifact() throws Exception {
        var response = upload("empty.zip", new byte[0]);

        assertEquals(201, response.statusCode());

        Number size = JsonPath.read(response.body(), "$.size");
        assertEquals(0L, size.longValue());
    }

    @Test
    void returnsNotFoundForUnknownArtifact() throws Exception {
        var response = client.send(
            HttpRequest.newBuilder(uri("/" + UUID.randomUUID())).GET().build(),
            HttpResponse.BodyHandlers.ofString()
        );

        assertEquals(404, response.statusCode());
        assertTrue(response.body().contains("Artifact not found"));
    }

    @Test
    void rejectsBlankMetadata() throws Exception {
        assertEquals(400, upload("Main.java", new byte[]{1}, " ", "HW-1").statusCode());
        assertEquals(400, upload("Main.java", new byte[]{1}, "Student", " ").statusCode());
    }

    private HttpResponse<String> upload(String name, byte[] content) throws Exception {
        return upload(name, content, "Student", "HW-1");
    }

    private HttpResponse<String> upload(
            String name, byte[] content, String student, String assignmentId)
            throws Exception {
        String boundary = UUID.randomUUID().toString();

        String header = "--" + boundary + "\r\n"
            + "Content-Disposition: form-data; name=\"student\"\r\n\r\n"
            + student + "\r\n"
            + "--" + boundary + "\r\n"
            + "Content-Disposition: form-data; name=\"assignmentId\"\r\n\r\n"
            + assignmentId + "\r\n"
            + "--" + boundary + "\r\n"
            + "Content-Disposition: form-data; name=\"file\"; filename=\"" + name + "\"\r\n"
            + "Content-Type: application/octet-stream\r\n\r\n";

        var body = HttpRequest.BodyPublishers.concat(
            HttpRequest.BodyPublishers.ofString(header),
            HttpRequest.BodyPublishers.ofByteArray(content),
            HttpRequest.BodyPublishers.ofString("\r\n--" + boundary + "--\r\n")
        );

        var request = HttpRequest.newBuilder(uri(""))
            .header("Content-Type", "multipart/form-data; boundary=" + boundary)
            .POST(body)
            .build();

        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private URI uri(String suffix) {
        return URI.create("http://localhost:" + port + "/internal/artifacts" + suffix);
    }
}
