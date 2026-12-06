package ru.kpo.vyshbuild.analysis.check;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class BuildAnalyzerTest {
    private final BuildAnalyzer analyzer = new BuildAnalyzer();

    @Test
    void acceptsJavaSource() {
        var result = analyzer.analyze("Main.java", bytes("public class Main {}"));

        assertTrue(result.successful());
        assertFalse(result.details().isEmpty());
    }

    @Test
    void rejectsEmptyArtifact() {
        assertFalse(analyzer.analyze("Main.java", new byte[0]).successful());
    }

    @Test
    void rejectsBlankJavaSource() {
        assertFalse(analyzer.analyze("Main.java", bytes(" \n\t")).successful());
    }

    @Test
    void rejectsJavaWithoutTypeDeclaration() {
        assertFalse(analyzer.analyze("Main.java", bytes("Hello world")).successful());
    }

    @Test
    void rejectsUnsupportedFormat() {
        assertFalse(analyzer.analyze("README.md", bytes("Homework")).successful());
    }

    @Test
    void acceptsMavenProject() throws IOException {
        byte[] archive = zip(Map.of(
            "pom.xml", "<project></project>",
            "src/main/java/Main.java", "public class Main {}"
        ));

        assertTrue(analyzer.analyze("project.zip", archive).successful());
    }

    @Test
    void acceptsNestedGradleProject() throws IOException {
        byte[] archive = zip(Map.of(
            "project/build.gradle.kts", "plugins { java }",
            "project/src/main/java/Main.java", "public class Main {}"
        ));

        assertTrue(analyzer.analyze("project.zip", archive).successful());
    }

    @Test
    void rejectsArchiveWithoutBuildFile() throws IOException {
        byte[] archive = zip(Map.of(
            "src/main/java/Main.java", "public class Main {}"
        ));

        assertFalse(analyzer.analyze("project.zip", archive).successful());
    }

    @Test
    void rejectsArchiveWithoutSources() throws IOException {
        byte[] archive = zip(Map.of(
            "pom.xml", "<project></project>"
        ));

        assertFalse(analyzer.analyze("project.zip", archive).successful());
    }

    @Test
    void rejectsDifferentProjectRoots() throws IOException {
        byte[] archive = zip(Map.of(
            "first/pom.xml", "<project></project>",
            "second/src/main/java/Main.java", "public class Main {}"
        ));

        assertFalse(analyzer.analyze("project.zip", archive).successful());
    }

    @Test
    void rejectsEmptyProjectFiles() throws IOException {
        byte[] archive = zip(Map.of(
            "pom.xml", "",
            "src/main/java/Main.java", ""
        ));

        assertFalse(analyzer.analyze("project.zip", archive).successful());
    }

    @Test
    void rejectsInvalidZip() {
        assertFalse(analyzer.analyze("project.zip", bytes("Not a ZIP")).successful());
    }

    @Test
    void rejectsTooManyEntries() throws IOException {
        var output = new ByteArrayOutputStream();

        try (var zip = new ZipOutputStream(output)) {
            for (int i = 0; i < 2001; i++) {
                zip.putNextEntry(new ZipEntry("file-" + i));
                zip.closeEntry();
            }
        }

        var result = analyzer.analyze("project.zip", output.toByteArray());

        assertFalse(result.successful());
        assertTrue(result.details().getFirst().contains("2000 entries"));
    }

    @Test
    void rejectsOversizedArchive() throws IOException {
        var output = new ByteArrayOutputStream();
        byte[] block = new byte[1024 * 1024];

        try (var zip = new ZipOutputStream(output)) {
            zip.putNextEntry(new ZipEntry("large.txt"));

            for (int i = 0; i < 51; i++) {
                zip.write(block);
            }

            zip.closeEntry();
        }

        var result = analyzer.analyze("project.zip", output.toByteArray());

        assertFalse(result.successful());
        assertTrue(result.details().getFirst().contains("50 MiB"));
    }

    private byte[] bytes(String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }

    private byte[] zip(Map<String, String> files) throws IOException {
        var output = new ByteArrayOutputStream();

        try (var zip = new ZipOutputStream(output)) {
            for (var file : files.entrySet()) {
                zip.putNextEntry(new ZipEntry(file.getKey()));
                zip.write(bytes(file.getValue()));
                zip.closeEntry();
            }
        }

        return output.toByteArray();
    }
}
