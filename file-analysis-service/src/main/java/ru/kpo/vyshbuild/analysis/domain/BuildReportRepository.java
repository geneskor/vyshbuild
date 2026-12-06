package ru.kpo.vyshbuild.analysis.domain;

import java.io.IOException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BuildReportRepository {
    void save(BuildReport report) throws IOException;

    Optional<BuildReport> findBySubmissionId(UUID submissionId) throws IOException;

    List<BuildReport> findByAssignmentId(String assignmentId) throws IOException;
}
