package ru.kpo.vyshbuild.gateway.client;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;

import java.time.Instant;
import java.util.UUID;
import java.util.function.Supplier;

@Component
public class ServiceClient {
    private final RestClient storing;
    private final RestClient analysis;

    public ServiceClient(
            @Value("${vyshbuild.storing.base-url}") String storingUrl,
            @Value("${vyshbuild.analysis.base-url}") String analysisUrl) {
        storing = createClient(storingUrl, 5000);
        analysis = createClient(analysisUrl, 15000);
    }

    private RestClient createClient(String baseUrl, int readTimeout) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(2000);
        factory.setReadTimeout(readTimeout);

        return RestClient.builder()
            .baseUrl(baseUrl)
            .requestFactory(factory)
            .build();
    }

    public StoredSubmission store(
            String student, String assignmentId,
            String fileName, byte[] content) {
        var parts = new LinkedMultiValueMap<String, Object>();

        parts.add("student", student);
        parts.add("assignmentId", assignmentId);

        parts.add("file", new ByteArrayResource(content) {
            @Override
            public String getFilename() {
                return fileName;
            }
        });

        var stored = request("File Storing Service", false,
            () -> storing.post()
                .uri("/internal/artifacts")
                .contentType(MediaType.MULTIPART_FORM_DATA)
                .body(parts)
                .retrieve()
                .body(StoredSubmission.class)
        );

        if (stored.artifactId() == null || stored.submissionId() == null
                || stored.submittedAt() == null
                || stored.student() == null || stored.assignmentId() == null) {
            throw new ResponseStatusException(
                HttpStatus.BAD_GATEWAY,
                "Invalid submission metadata from File Storing Service"
            );
        }

        return stored;
    }

    public JsonNode analyze(StoredSubmission submission) {
        var command = new AnalyzeRequest(
            submission.submissionId(),
            submission.artifactId(),
            submission.student(),
            submission.assignmentId(),
            submission.submittedAt()
        );

        return request("File Analysis Service", false,
            () -> analysis.post()
                .uri("/internal/reports")
                .contentType(MediaType.APPLICATION_JSON)
                .body(command)
                .retrieve()
                .body(JsonNode.class)
        );
    }

    public JsonNode report(UUID submissionId) {
        return request("File Analysis Service", true,
            () -> analysis.get()
                .uri("/internal/reports/{submissionId}", submissionId)
                .retrieve()
                .body(JsonNode.class)
        );
    }

    public JsonNode summary(String assignmentId) {
        return request("File Analysis Service", false,
            () -> analysis.get()
                .uri("/internal/assignments/{assignmentId}/reports", assignmentId)
                .retrieve()
                .body(JsonNode.class)
        );
    }

    private <T> T request(
            String service, boolean allowNotFound, Supplier<T> action) {
        try {
            T result = action.get();

            if (result == null || result instanceof JsonNode node && node.isNull()) {
                throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY, service + " returned an empty response"
                );
            }

            return result;
        } catch (ResourceAccessException exception) {
            throw new ResponseStatusException(
                HttpStatus.SERVICE_UNAVAILABLE,
                service + " is unavailable",
                exception
            );
        } catch (RestClientResponseException exception) {
            int status = exception.getStatusCode().value();

            if (status == 404 && allowNotFound) {
                throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND, "Build report not found"
                );
            }

            if (status == 503 || status == 504) {
                throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    service + " is unavailable",
                    exception
                );
            }

            if (status == 413) {
                throw new ResponseStatusException(
                    HttpStatus.CONTENT_TOO_LARGE, "Artifact is too large"
                );
            }

            throw new ResponseStatusException(
                HttpStatus.BAD_GATEWAY,
                service + " returned HTTP " + status,
                exception
            );
        } catch (RestClientException exception) {
            throw new ResponseStatusException(
                HttpStatus.BAD_GATEWAY,
                "Invalid response from " + service,
                exception
            );
        }
    }

    public record StoredSubmission(
        UUID artifactId,
        String fileName,
        long size,
        UUID submissionId,
        String student,
        String assignmentId,
        Instant submittedAt
    ) {
    }

    private record AnalyzeRequest(
        UUID submissionId,
        UUID artifactId,
        String student,
        String assignmentId,
        Instant submittedAt
    ) {
    }
}
