package ru.kpo.vyshbuild.analysis.application;

import org.springframework.stereotype.Service;
import ru.kpo.vyshbuild.analysis.check.BuildAnalyzer;
import ru.kpo.vyshbuild.analysis.domain.BuildReport;
import ru.kpo.vyshbuild.analysis.domain.BuildReportRepository;

import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
public class BuildService {
    private final ArtifactReader artifactReader;
    private final BuildAnalyzer analyzer;
    private final BuildReportRepository repository;

    public BuildService(
            ArtifactReader artifactReader,
            BuildAnalyzer analyzer,
            BuildReportRepository repository) {
        this.artifactReader = artifactReader;
        this.analyzer = analyzer;
        this.repository = repository;
    }

    public BuildReport analyze(AnalyzeCommand command) throws IOException {
        validate(command);

        var artifact = artifactReader.read(command.artifactId());
        var result = analyzer.analyze(artifact.fileName(), artifact.content());

        var report = BuildReport.completed(
            command.submissionId(),
            command.artifactId(),
            command.student(),
            command.assignmentId(),
            command.submittedAt(),
            Instant.now(),
            result.successful(),
            result.details()
        );

        repository.save(report);

        return report;
    }

    public Optional<BuildReport> find(UUID submissionId) throws IOException {
        return repository.findBySubmissionId(submissionId);
    }

    public AssignmentSummary summary(String assignmentId) throws IOException {
        if (assignmentId == null || assignmentId.isBlank()) {
            throw new IllegalArgumentException("Assignment must not be blank");
        }

        String id = assignmentId.strip();
        List<BuildReport> reports = repository.findByAssignmentId(id);
        long passed = reports.stream().filter(BuildReport::successful).count();

        return new AssignmentSummary(
            id, reports.size(), passed, reports.size() - passed, reports
        );
    }

    private void validate(AnalyzeCommand command) {
        if (command == null || command.submissionId() == null
                || command.artifactId() == null || command.submittedAt() == null) {
            throw new IllegalArgumentException("Missing submission metadata");
        }

        if (command.student() == null || command.student().isBlank()) {
            throw new IllegalArgumentException("Student must not be blank");
        }

        if (command.assignmentId() == null || command.assignmentId().isBlank()) {
            throw new IllegalArgumentException("Assignment must not be blank");
        }
    }

    public record AnalyzeCommand(
        UUID submissionId,
        UUID artifactId,
        String student,
        String assignmentId,
        Instant submittedAt
    ) {
    }

    public record AssignmentSummary(
        String assignmentId,
        long total,
        long passed,
        long failed,
        List<BuildReport> reports
    ) {
    }
}
