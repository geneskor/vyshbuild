import json
import subprocess
import tempfile
import uuid
from pathlib import Path

BASE_URL = "http://127.0.0.1:8080"
ASSIGNMENT = "E2E-" + uuid.uuid4().hex[:8]


def compose(*args, capture=False):
    return subprocess.run(
        ["docker", "compose", *args],
        check=True,
        text=True,
        capture_output=capture
    ).stdout


def start_services():
    compose("up", "-d", "--wait", "--wait-timeout", "120")


def request(path, expected, *args):
    response = subprocess.run(
        [
            "curl", "-sS", "--max-time", "25",
            "-w", "\n%{http_code}",
            *args,
            BASE_URL + path
        ],
        check=True,
        text=True,
        capture_output=True
    ).stdout

    body, status = response.rsplit("\n", 1)

    assert int(status) == expected, (
        f"{path}: expected {expected}, received {status}: {body}"
    )

    return json.loads(body)


def submit(file, expected=201, student="Test Student", assignment=ASSIGNMENT):
    return request(
        "/submissions", expected,
        "--form-string", f"student={student}",
        "--form-string", f"assignmentId={assignment}",
        "-F", f"file=@{file}"
    )


def report(submission_id, expected=200):
    return request(f"/submissions/{submission_id}/report", expected)


def summary(assignment=ASSIGNMENT, expected=200):
    return request(f"/assignments/{assignment}/reports", expected)


def check(condition, message):
    assert condition, message
    print(f"PASS: {message}", flush=True)


def stored_metadata(artifact_id):
    return json.loads(compose(
        "exec", "-T", "file-storing-service",
        "cat", f"/data/artifacts/{artifact_id}/submission.json",
        capture=True
    ))


def main():
    with tempfile.TemporaryDirectory() as directory:
        valid = Path(directory) / "Main.java"
        empty = Path(directory) / "Empty.java"

        valid.write_text("public class Main {}")
        empty.write_bytes(b"")

        start_services()

        try:
            passed = submit(valid)

            check(
                passed["status"] == "PASSED"
                and passed["successful"] is True,
                "Successful submission"
            )

            failed = submit(empty)

            check(
                failed["status"] == "FAILED"
                and failed["successful"] is False,
                "Failed build report"
            )

            check(
                passed["submissionId"] != failed["submissionId"],
                "Unique submission identifiers"
            )

            check(
                report(passed["submissionId"]) == passed,
                "Individual report"
            )

            result = summary()

            check(
                result["total"] == 2
                and result["passed"] == 1
                and result["failed"] == 1
                and len(result["reports"]) == 2,
                "Assignment summary"
            )

            check(
                summary(ASSIGNMENT + "-UNKNOWN")["total"] == 0,
                "Assignment isolation"
            )

            submit(valid, expected=400, student=" ")

            check(
                summary()["total"] == 2,
                "Invalid submission rejected"
            )

            report(str(uuid.uuid4()), expected=404)
            check(True, "Unknown report returns 404")

            compose(
                "stop",
                "file-analysis-service",
                "file-storing-service"
            )
            start_services()

            check(
                report(passed["submissionId"]) == passed
                and report(failed["submissionId"]) == failed,
                "Reports survive service restart"
            )

            metadata = stored_metadata(passed["artifactId"])

            check(
                metadata["submissionId"] == passed["submissionId"]
                and metadata["assignmentId"] == ASSIGNMENT,
                "Submission metadata survives restart"
            )

            content = compose(
                "exec", "-T", "file-storing-service",
                "cat", f"/data/artifacts/{passed['artifactId']}/content",
                capture=True
            )

            check(
                content == valid.read_text(),
                "Artifact survives restart"
            )

            compose("stop", "file-storing-service")

            error = submit(valid, expected=503)

            check(
                "File Storing Service" in error["detail"],
                "Storing Service outage returns 503"
            )

            start_services()

            compose("stop", "file-analysis-service")

            error = submit(
                valid,
                expected=503,
                assignment=ASSIGNMENT + "-OUTAGE"
            )

            check(
                error["artifactStored"] is True
                and bool(error["submissionId"])
                and bool(error["artifactId"]),
                "Analysis outage preserves submission identifiers"
            )

            metadata = stored_metadata(error["artifactId"])

            check(
                metadata["submissionId"] == error["submissionId"],
                "Artifact persisted during Analysis Service outage"
            )

            summary(expected=503)
            check(True, "Unavailable report service returns 503")

            start_services()

            report(error["submissionId"], expected=404)
            check(True, "Infrastructure failure creates no false build report")

            check(
                summary()["total"] == 2,
                "System recovers after service outages"
            )

        finally:
            start_services()

        print("\nE2E SUCCESS", flush=True)


if __name__ == "__main__":
    main()
