package ru.kpo.vyshbuild.storing;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ru.kpo.vyshbuild.storing.storage.ArtifactStorage;

import tools.jackson.databind.json.JsonMapper;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ArtifactStorageTest {
    @TempDir
    Path directory;

    @Test
    void storesArtifactAndReadsItAfterRestart() throws IOException {
        var storage = new ArtifactStorage(directory.toString(), JsonMapper.builder().build());
        byte[] content = {1, 2, 3};

        var stored = storage.store(
            "Main.java", new ByteArrayInputStream(content), " Student ", " HW-1 "
        );
        var saved = stored.artifact();

        var restartedStorage = new ArtifactStorage(directory.toString(), JsonMapper.builder().build());
        var loaded = restartedStorage.find(saved.artifactId()).orElseThrow();

        assertEquals(
            stored.submission(),
            restartedStorage.findSubmission(saved.artifactId()).orElseThrow()
        );
        assertEquals("Student", stored.submission().student());
        assertEquals("HW-1", stored.submission().assignmentId());
        assertNotNull(stored.submission().submissionId());
        assertNotNull(stored.submission().submittedAt());

        assertEquals(saved.artifactId(), loaded.artifactId());
        assertEquals("Main.java", loaded.fileName());
        assertEquals(3L, loaded.size());
        assertArrayEquals(content, Files.readAllBytes(loaded.path()));
    }

    @Test
    void acceptsEmptyArtifact() throws IOException {
        var storage = new ArtifactStorage(directory.toString(), JsonMapper.builder().build());

        var artifact = storage.store("empty.zip", new ByteArrayInputStream(new byte[0]), "Student", "HW-1").artifact();

        assertEquals(0L, artifact.size());
        assertTrue(storage.find(artifact.artifactId()).isPresent());
    }

    @Test
    void removesPathFromOriginalFileName() throws IOException {
        var storage = new ArtifactStorage(directory.toString(), JsonMapper.builder().build());

        var artifact = storage.store("../../Main.java", new ByteArrayInputStream(new byte[]{1}), "Student", "HW-1").artifact();

        assertEquals("Main.java", artifact.fileName());
        assertTrue(artifact.path().startsWith(directory));
    }

    @Test
    void returnsEmptyForUnknownArtifact() throws IOException {
        var storage = new ArtifactStorage(directory.toString(), JsonMapper.builder().build());

        assertTrue(storage.find(UUID.randomUUID()).isEmpty());
    }

    @Test
    void rejectsBlankMetadataBeforeSaving() throws IOException {
        var storage = new ArtifactStorage(
            directory.toString(), JsonMapper.builder().build()
        );

        assertThrows(IllegalArgumentException.class, () -> storage.store(
            "Main.java", new ByteArrayInputStream(new byte[]{1}), " ", "HW-1"
        ));

        assertThrows(IllegalArgumentException.class, () -> storage.store(
            "Main.java", new ByteArrayInputStream(new byte[]{1}), "Student", " "
        ));

        try (var files = Files.list(directory)) {
            assertEquals(0L, files.count());
        }
    }

    @Test
    void removesIncompleteUploadOnFailure() throws IOException {
        var storage = new ArtifactStorage(directory.toString(), JsonMapper.builder().build());

        InputStream brokenInput = new InputStream() {
            @Override
            public int read() throws IOException {
                throw new IOException("Read failed");
            }
        };

        assertThrows(IOException.class, () -> storage.store("broken.zip", brokenInput, "Student", "HW-1"));

        try (var files = Files.list(directory)) {
            assertEquals(0L, files.count());
        }
    }
}
