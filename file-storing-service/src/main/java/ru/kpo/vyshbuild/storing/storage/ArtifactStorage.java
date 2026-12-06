package ru.kpo.vyshbuild.storing.storage;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.UUID;

@Service
public class ArtifactStorage {
    private final Path directory;
    private final JsonMapper mapper;

    public ArtifactStorage(
            @Value("${vyshbuild.storage.directory}") String directory,
            JsonMapper mapper) {
        this.directory = Path.of(directory).toAbsolutePath().normalize();
        this.mapper = mapper;
    }

    public StoredSubmission store(
            String originalName, InputStream input,
            String student, String assignmentId) throws IOException {
        var submission = new Submission(
            UUID.randomUUID(),
            requireText(student, "Student"),
            requireText(assignmentId, "Assignment"),
            Instant.now()
        );

        UUID artifactId = UUID.randomUUID();
        String fileName = normalizeFileName(originalName);

        Files.createDirectories(directory);

        Path destination = directory.resolve(artifactId.toString());
        Path temporary = Files.createTempDirectory(directory, ".upload-");

        try {
            long size = Files.copy(input, temporary.resolve("content"));
            Files.writeString(temporary.resolve("filename.txt"), fileName);
            Files.write(
                temporary.resolve("submission.json"),
                mapper.writeValueAsBytes(submission)
            );
            Files.move(temporary, destination);

            var artifact = new StoredArtifact(
                artifactId, fileName, size, destination.resolve("content")
            );

            return new StoredSubmission(artifact, submission);
        } catch (JacksonException exception) {
            throw new IOException("Cannot serialize submission", exception);
        } finally {
            Files.deleteIfExists(temporary.resolve("content"));
            Files.deleteIfExists(temporary.resolve("filename.txt"));
            Files.deleteIfExists(temporary.resolve("submission.json"));
            Files.deleteIfExists(temporary);
        }
    }

    public Optional<StoredArtifact> find(UUID artifactId) throws IOException {
        Path folder = directory.resolve(artifactId.toString());

        if (!Files.isDirectory(folder)) {
            return Optional.empty();
        }

        Path content = folder.resolve("content");
        String fileName = Files.readString(folder.resolve("filename.txt"));

        return Optional.of(new StoredArtifact(
            artifactId, fileName, Files.size(content), content
        ));
    }

    public Optional<Submission> findSubmission(UUID artifactId) throws IOException {
        Path file = directory.resolve(artifactId.toString()).resolve("submission.json");

        if (Files.notExists(file)) {
            return Optional.empty();
        }

        try {
            return Optional.of(
                mapper.readValue(Files.readAllBytes(file), Submission.class)
            );
        } catch (JacksonException exception) {
            throw new IOException("Cannot deserialize submission", exception);
        }
    }

    private String requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " must not be blank");
        }

        return value.strip();
    }

    private String normalizeFileName(String originalName) {
        if (originalName == null) {
            return "artifact";
        }

        String normalized = originalName.replace('\\', '/');
        String name = normalized.substring(normalized.lastIndexOf('/') + 1);

        if (name.isBlank() || name.equals(".") || name.equals("..")
                || name.chars().anyMatch(Character::isISOControl)) {
            return "artifact";
        }

        return name;
    }

    public record Submission(
        UUID submissionId,
        String student,
        String assignmentId,
        Instant submittedAt
    ) {
    }

    public record StoredSubmission(StoredArtifact artifact, Submission submission) {
    }

    public record StoredArtifact(UUID artifactId, String fileName, long size, Path path) {
    }
}
