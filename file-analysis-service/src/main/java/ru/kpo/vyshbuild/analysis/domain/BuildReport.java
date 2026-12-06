package ru.kpo.vyshbuild.analysis.domain;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

public record BuildReport(
    UUID submissionId,
    UUID artifactId,
    String student,
    String assignmentId,
    Instant submittedAt,
    Instant analyzedAt,
    Status status,
    boolean successful,
    List<String> details
) {
    public BuildReport {
        Objects.requireNonNull(submissionId);
        Objects.requireNonNull(artifactId);
        Objects.requireNonNull(submittedAt);
        Objects.requireNonNull(analyzedAt);
        Objects.requireNonNull(status);

        student = requireText(student, "Student");
        assignmentId = requireText(assignmentId, "Assignment");

        if ((status == Status.PASSED) != successful) {
            throw new IllegalArgumentException("Status does not match build result");
        }

        details = List.copyOf(details);

        if (details.isEmpty() || details.stream().anyMatch(String::isBlank)) {
            throw new IllegalArgumentException("Build details must not be empty");
        }
    }

    public static BuildReport completed(
            UUID submissionId, UUID artifactId,
            String student, String assignmentId,
            Instant submittedAt, Instant analyzedAt,
            boolean successful, List<String> details) {
        return new BuildReport(
            submissionId, artifactId, student, assignmentId,
            submittedAt, analyzedAt,
            successful ? Status.PASSED : Status.FAILED,
            successful, details
        );
    }

    private static String requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " must not be blank");
        }

        return value.strip();
    }

    public enum Status {
        PASSED,
        FAILED
    }
}
