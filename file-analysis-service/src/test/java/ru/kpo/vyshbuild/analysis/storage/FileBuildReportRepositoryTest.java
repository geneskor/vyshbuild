package ru.kpo.vyshbuild.analysis.storage;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ru.kpo.vyshbuild.analysis.domain.BuildReport;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class FileBuildReportRepositoryTest {
    @TempDir
    Path directory;

    private final Instant now = Instant.parse("2026-01-01T10:00:00Z");

    @Test
    void restoresReportAfterRestart() throws IOException {
        var report = report("HW-1", now, true);

        repository().save(report);

        var restored = repository()
            .findBySubmissionId(report.submissionId())
            .orElseThrow();

        assertEquals(report, restored);
    }

    @Test
    void returnsEmptyForUnknownReport() throws IOException {
        assertTrue(repository().findBySubmissionId(UUID.randomUUID()).isEmpty());
        assertTrue(repository().findByAssignmentId("HW-1").isEmpty());
    }

    @Test
    void filtersReportsByAssignmentAndSortsBySubmissionTime() throws IOException {
        var repository = repository();
        var first = report("HW-1", now, true);
        var second = report("HW-1", now.plusSeconds(60), false);
        var another = report("HW-2", now, true);

        repository.save(second);
        repository.save(another);
        repository.save(first);

        assertEquals(List.of(first, second),
            repository.findByAssignmentId("HW-1"));
    }

    @Test
    void storesOnlyOneReportPerSubmission() throws IOException {
        var repository = repository();
        var original = report("HW-1", now, false);

        var updated = BuildReport.completed(
            original.submissionId(), original.artifactId(),
            original.student(), original.assignmentId(),
            original.submittedAt(), now.plusSeconds(1),
            true, List.of("Valid project")
        );

        repository.save(original);
        repository.save(updated);

        assertEquals(List.of(updated), repository.findByAssignmentId("HW-1"));
    }

    @Test
    void doesNotSilentlyIgnoreCorruptedReport() throws IOException {
        UUID id = UUID.randomUUID();
        Files.writeString(directory.resolve(id + ".json"), "Invalid JSON");

        assertThrows(IOException.class,
            () -> repository().findBySubmissionId(id));
    }

    private FileBuildReportRepository repository() {
        return new FileBuildReportRepository(
            directory.toString(), JsonMapper.builder().build()
        );
    }

    private BuildReport report(String assignmentId, Instant time, boolean successful) {
        return BuildReport.completed(
            UUID.randomUUID(), UUID.randomUUID(),
            "Student", assignmentId, time, time,
            successful, List.of(successful ? "Valid project" : "Invalid project")
        );
    }
}
