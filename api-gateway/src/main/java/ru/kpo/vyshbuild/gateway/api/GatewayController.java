package ru.kpo.vyshbuild.gateway.api;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import ru.kpo.vyshbuild.gateway.application.SubmissionService;
import tools.jackson.databind.JsonNode;

import java.io.IOException;
import java.util.UUID;

@RestController
public class GatewayController {
    private final SubmissionService service;

    public GatewayController(SubmissionService service) {
        this.service = service;
    }

    @PostMapping(
        value = "/submissions",
        consumes = MediaType.MULTIPART_FORM_DATA_VALUE
    )
    @ResponseStatus(HttpStatus.CREATED)
    public JsonNode submit(
            @RequestParam("student") String student,
            @RequestParam("assignmentId") String assignmentId,
            @RequestParam("file") MultipartFile file) throws IOException {
        return service.submit(
            student, assignmentId,
            file.getOriginalFilename(), file.getBytes()
        );
    }

    @GetMapping("/submissions/{submissionId}/report")
    public JsonNode report(
            @PathVariable("submissionId") UUID submissionId) {
        return service.report(submissionId);
    }

    @GetMapping("/assignments/{assignmentId}/reports")
    public JsonNode summary(
            @PathVariable("assignmentId") String assignmentId) {
        return service.summary(assignmentId);
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ProblemDetail handleStatus(ResponseStatusException exception) {
        return exception.getBody();
    }

    @ExceptionHandler(IOException.class)
    public ProblemDetail handleFileError(IOException exception) {
        return ProblemDetail.forStatusAndDetail(
            HttpStatus.INTERNAL_SERVER_ERROR,
            "Cannot read uploaded artifact"
        );
    }
}
