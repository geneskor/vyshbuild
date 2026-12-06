package ru.kpo.vyshbuild.analysis.domain;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class BuildReportTest {
    private final UUID submissionId = UUID.randomUUID();
    private final UUID artifactId = UUID.randomUUID();
    private final Instant now = Instant.parse("2026-01-01T10:00:00Z");

    @Test
    void createsMatchingStatusAndResult() {
        var passed = create("Student", true, List.of("Valid project"));
        var failed = create("Student", false, List.of("Empty file"));

        assertEquals(BuildReport.Status.PASSED, passed.status());
        assertTrue(passed.successful());
        assertEquals(BuildReport.Status.FAILED, failed.status());
        assertFalse(failed.successful());
    }

    @Test
    void rejectsContradictoryStatus() {
        assertThrows(IllegalArgumentException.class, () -> new BuildReport(
            submissionId, artifactId, "Student", "HW-1",
            now, now, BuildReport.Status.PASSED, false,
            List.of("Invalid result")
        ));
    }

    @Test
    void rejectsBlankStudent() {
        assertThrows(IllegalArgumentException.class,
            () -> create(" ", true, List.of("Valid project")));
    }

    @Test
    void rejectsEmptyDetails() {
        assertThrows(IllegalArgumentException.class,
            () -> create("Student", true, List.of()));
    }

    @Test
    void protectsDetailsFromExternalChanges() {
        var details = new ArrayList<>(List.of("Valid project"));
        var report = create("Student", true, details);

        details.clear();

        assertEquals(List.of("Valid project"), report.details());
        assertThrows(UnsupportedOperationException.class,
            () -> report.details().add("New detail"));
    }

    private BuildReport create(String student, boolean successful, List<String> details) {
        return BuildReport.completed(
            submissionId, artifactId, student, "HW-1",
            now, now, successful, details
        );
    }
}
