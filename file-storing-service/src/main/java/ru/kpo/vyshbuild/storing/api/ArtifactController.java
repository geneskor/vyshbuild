package ru.kpo.vyshbuild.storing.api;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import ru.kpo.vyshbuild.storing.storage.ArtifactStorage;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.time.Instant;

@RestController
@RequestMapping("/internal/artifacts")
public class ArtifactController {
    private static final Logger log = LoggerFactory.getLogger(ArtifactController.class);

    private final ArtifactStorage storage;

    public ArtifactController(ArtifactStorage storage) {
        this.storage = storage;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public ArtifactResponse upload(
            @RequestParam("student") String student,
            @RequestParam("assignmentId") String assignmentId,
            @RequestParam("file") MultipartFile file) throws IOException {
        try (InputStream input = file.getInputStream()) {
            var stored = storage.store(
                file.getOriginalFilename(), input, student, assignmentId
            );

            var artifact = stored.artifact();
            var submission = stored.submission();

            return new ArtifactResponse(
                artifact.artifactId(),
                artifact.fileName(),
                artifact.size(),
                submission.submissionId(),
                submission.student(),
                submission.assignmentId(),
                submission.submittedAt()
            );
        }
    }

    @GetMapping("/{artifactId}")
    public ResponseEntity<Resource> download(@PathVariable("artifactId") UUID artifactId)
            throws IOException {
        var artifact = storage.find(artifactId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Artifact not found"));

        String disposition = ContentDisposition.attachment()
            .filename(artifact.fileName(), StandardCharsets.UTF_8)
            .build().toString();

        return ResponseEntity.ok()
            .contentType(MediaType.APPLICATION_OCTET_STREAM)
            .contentLength(artifact.size())
            .header(HttpHeaders.CONTENT_DISPOSITION, disposition)
            .body(new FileSystemResource(artifact.path()));
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ProblemDetail handleStatusException(ResponseStatusException exception) {
        return exception.getBody();
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ProblemDetail handleInvalidRequest(IllegalArgumentException exception) {
        return ProblemDetail.forStatusAndDetail(
            HttpStatus.BAD_REQUEST, exception.getMessage()
        );
    }

    @ExceptionHandler(IOException.class)
    public ProblemDetail handleStorageException(IOException exception) {
        log.error("Artifact storage operation failed", exception);
        return ProblemDetail.forStatusAndDetail(
            HttpStatus.INTERNAL_SERVER_ERROR, "Artifact storage operation failed"
        );
    }

    public record ArtifactResponse(
        UUID artifactId,
        String fileName,
        long size,
        UUID submissionId,
        String student,
        String assignmentId,
        Instant submittedAt
    ) {
    }
}
