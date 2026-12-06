package ru.kpo.vyshbuild.analysis.application;

import java.util.UUID;

public interface ArtifactReader {
    Artifact read(UUID artifactId);

    record Artifact(String fileName, byte[] content) {
    }

    enum Failure {
        NOT_FOUND,
        UNAVAILABLE,
        INVALID_RESPONSE
    }

    class ReadException extends RuntimeException {
        private final Failure reason;

        public ReadException(Failure reason, String message, Throwable cause) {
            super(message, cause);
            this.reason = reason;
        }

        public Failure reason() {
            return reason;
        }
    }
}
