package ru.kpo.vyshbuild.analysis.check;

import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

@Component
public class BuildAnalyzer {
    private static final int MAX_ENTRIES = 2000;
    private static final long MAX_UNCOMPRESSED_SIZE = 50L * 1024 * 1024;

    private static final Pattern JAVA_TYPE = Pattern.compile(
        "\\b(?:class|interface|enum|record)\\s+\\p{javaJavaIdentifierStart}\\p{javaJavaIdentifierPart}*"
    );

    public BuildCheck analyze(String fileName, byte[] content) {
        if (content.length == 0) {
            return failed("Artifact is empty");
        }

        String name = fileName.toLowerCase(Locale.ROOT);

        if (name.endsWith(".java")) {
            return analyzeJava(content);
        }

        if (name.endsWith(".zip")) {
            return analyzeZip(content);
        }

        return failed("Unsupported artifact format");
    }

    private BuildCheck analyzeJava(byte[] content) {
        String source = new String(content, StandardCharsets.UTF_8);

        if (source.isBlank()) {
            return failed("Java source is blank");
        }

        if (!JAVA_TYPE.matcher(source).find()) {
            return failed("No Java type declaration found");
        }

        return passed("Java type declaration found");
    }

    private BuildCheck analyzeZip(byte[] content) {
        Set<String> buildRoots = new HashSet<>();
        Set<String> sourceRoots = new HashSet<>();

        int entries = 0;
        long totalSize = 0;
        byte[] buffer = new byte[8192];

        try (var zip = new ZipInputStream(new ByteArrayInputStream(content))) {
            ZipEntry entry;

            while ((entry = zip.getNextEntry()) != null) {
                if (++entries > MAX_ENTRIES) {
                    return failed("ZIP exceeds 2000 entries");
                }

                long entrySize = 0;
                int read;

                while ((read = zip.read(buffer)) != -1) {
                    entrySize += read;
                    totalSize += read;

                    if (totalSize > MAX_UNCOMPRESSED_SIZE) {
                        return failed("ZIP exceeds 50 MiB of uncompressed data");
                    }
                }

                if (!entry.isDirectory() && entrySize > 0) {
                    registerProjectFile(entry.getName(), buildRoots, sourceRoots);
                }

                zip.closeEntry();
            }
        } catch (IOException | IllegalArgumentException exception) {
            return failed("Invalid or corrupted ZIP archive");
        }

        if (entries == 0) {
            return failed("ZIP is empty or invalid");
        }

        if (buildRoots.isEmpty()) {
            return failed("No non-empty Maven or Gradle build file found");
        }

        if (sourceRoots.isEmpty()) {
            return failed("No non-empty Java sources found in src/main/java");
        }

        if (sourceRoots.stream().noneMatch(buildRoots::contains)) {
            return failed("Build file and Java sources belong to different project roots");
        }

        return passed("Build file and Java sources found in the same project");
    }

    private void registerProjectFile(
            String name, Set<String> buildRoots, Set<String> sourceRoots) {
        if (name.startsWith("__MACOSX/")) {
            return;
        }

        int lastSlash = name.lastIndexOf('/');
        String fileName = name.substring(lastSlash + 1);

        if (fileName.equals("pom.xml")
                || fileName.equals("build.gradle")
                || fileName.equals("build.gradle.kts")) {
            buildRoots.add(name.substring(0, lastSlash + 1));
        }

        String marker = "src/main/java/";
        int sourceIndex = name.indexOf(marker);

        if (name.endsWith(".java") && sourceIndex >= 0
                && (sourceIndex == 0 || name.charAt(sourceIndex - 1) == '/')) {
            sourceRoots.add(name.substring(0, sourceIndex));
        }
    }

    private BuildCheck passed(String detail) {
        return new BuildCheck(true, List.of(detail));
    }

    private BuildCheck failed(String detail) {
        return new BuildCheck(false, List.of(detail));
    }

    public record BuildCheck(boolean successful, List<String> details) {
        public BuildCheck {
            details = List.copyOf(details);
        }
    }
}
