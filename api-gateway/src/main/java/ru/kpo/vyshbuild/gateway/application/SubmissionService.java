package ru.kpo.vyshbuild.gateway.application;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import ru.kpo.vyshbuild.gateway.client.ServiceClient;
import tools.jackson.databind.JsonNode;

import java.util.UUID;

@Service
public class SubmissionService {
    private final ServiceClient client;

    public SubmissionService(ServiceClient client) {
        this.client = client;
    }

    public JsonNode submit(
            String student, String assignmentId,
            String fileName, byte[] content) {
        student = requireText(student, "Student");
        assignmentId = requireText(assignmentId, "Assignment");

        if (fileName == null || fileName.isBlank()
                || fileName.chars().anyMatch(Character::isISOControl)) {
            fileName = "artifact";
        }

        var stored = client.store(student, assignmentId, fileName, content);

        try {
            return client.analyze(stored);
        } catch (ResponseStatusException exception) {
            exception.getBody().setProperty("artifactStored", true);
            exception.getBody().setProperty("submissionId", stored.submissionId());
            exception.getBody().setProperty("artifactId", stored.artifactId());
            throw exception;
        }
    }

    public JsonNode report(UUID submissionId) {
        return client.report(submissionId);
    }

    public JsonNode summary(String assignmentId) {
        return client.summary(requireText(assignmentId, "Assignment"));
    }

    private String requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST, field + " must not be blank"
            );
        }

        return value.strip();
    }
}
