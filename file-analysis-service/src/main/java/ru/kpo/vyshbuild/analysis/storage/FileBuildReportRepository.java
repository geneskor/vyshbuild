package ru.kpo.vyshbuild.analysis.storage;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Repository;
import ru.kpo.vyshbuild.analysis.domain.BuildReport;
import ru.kpo.vyshbuild.analysis.domain.BuildReportRepository;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.file.*;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class FileBuildReportRepository implements BuildReportRepository {
    private final Path directory;
    private final JsonMapper mapper;

    public FileBuildReportRepository(
            @Value("${vyshbuild.reports.directory}") String directory,
            JsonMapper mapper) {
        this.directory = Path.of(directory).toAbsolutePath().normalize();
        this.mapper = mapper;
    }

    @Override
    public void save(BuildReport report) throws IOException {
        Files.createDirectories(directory);
        Path temporary = Files.createTempFile(directory, ".report-", ".tmp");

        try {
            Files.write(temporary, mapper.writeValueAsBytes(report));

            Path destination = path(report.submissionId());

            try {
                Files.move(temporary, destination,
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException exception) {
                Files.move(temporary, destination,
                    StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (JacksonException exception) {
            throw new IOException("Cannot serialize build report", exception);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    @Override
    public Optional<BuildReport> findBySubmissionId(UUID submissionId)
            throws IOException {
        try {
            return Optional.of(read(path(submissionId)));
        } catch (NoSuchFileException exception) {
            return Optional.empty();
        }
    }

    @Override
    public List<BuildReport> findByAssignmentId(String assignmentId)
            throws IOException {
        if (Files.notExists(directory)) {
            return List.of();
        }

        List<BuildReport> reports = new ArrayList<>();

        try (var files = Files.newDirectoryStream(directory, "*.json")) {
            for (Path file : files) {
                BuildReport report = read(file);

                if (report.assignmentId().equals(assignmentId)) {
                    reports.add(report);
                }
            }
        }

        reports.sort(
            Comparator.comparing(BuildReport::submittedAt)
                .thenComparing(BuildReport::submissionId)
        );

        return List.copyOf(reports);
    }

    private BuildReport read(Path file) throws IOException {
        try {
            return mapper.readValue(Files.readAllBytes(file), BuildReport.class);
        } catch (JacksonException exception) {
            throw new IOException("Cannot deserialize build report", exception);
        }
    }

    private Path path(UUID submissionId) {
        return directory.resolve(submissionId + ".json");
    }
}
