package ru.kpo.vyshbuild.analysis.api;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import ru.kpo.vyshbuild.analysis.application.ArtifactReader;
import ru.kpo.vyshbuild.analysis.application.BuildService;
import ru.kpo.vyshbuild.analysis.domain.BuildReport;

import java.io.IOException;
import java.util.UUID;

@RestController
@RequestMapping("/internal")
public class ReportController {
    private static final Logger log = LoggerFactory.getLogger(ReportController.class);

    private final BuildService service;

    public ReportController(BuildService service) {
        this.service = service;
    }

    @PostMapping("/reports")
    @ResponseStatus(HttpStatus.CREATED)
    public BuildReport analyze(@RequestBody BuildService.AnalyzeCommand command)
            throws IOException {
        return service.analyze(command);
    }

    @GetMapping("/reports/{submissionId}")
    public BuildReport find(@PathVariable("submissionId") UUID submissionId)
            throws IOException {
        return service.find(submissionId)
            .orElseThrow(() -> new ResponseStatusException(
                HttpStatus.NOT_FOUND, "Build report not found"
            ));
    }

    @GetMapping("/assignments/{assignmentId}/reports")
    public BuildService.AssignmentSummary summary(
            @PathVariable("assignmentId") String assignmentId) throws IOException {
        return service.summary(assignmentId);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ProblemDetail handleInvalidRequest(IllegalArgumentException exception) {
        return ProblemDetail.forStatusAndDetail(
            HttpStatus.BAD_REQUEST, exception.getMessage()
        );
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ProblemDetail handleStatus(ResponseStatusException exception) {
        return exception.getBody();
    }

    @ExceptionHandler(ArtifactReader.ReadException.class)
    public ProblemDetail handleArtifactError(ArtifactReader.ReadException exception) {
        HttpStatus status = switch (exception.reason()) {
            case NOT_FOUND -> HttpStatus.NOT_FOUND;
            case UNAVAILABLE -> HttpStatus.SERVICE_UNAVAILABLE;
            case INVALID_RESPONSE -> HttpStatus.BAD_GATEWAY;
        };

        return ProblemDetail.forStatusAndDetail(status, exception.getMessage());
    }

    @ExceptionHandler(IOException.class)
    public ProblemDetail handleStorageError(IOException exception) {
        log.error("Report storage operation failed", exception);

        return ProblemDetail.forStatusAndDetail(
            HttpStatus.INTERNAL_SERVER_ERROR, "Report storage operation failed"
        );
    }
}
