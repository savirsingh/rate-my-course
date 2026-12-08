"""Generate or launch the full-catalogue presentation from any checkout."""
import argparse
import os
import subprocess
import sys
from pathlib import Path

from demo_review_export import v2_row
from demo_reviews import (KIND, PRESENTATION, REPORT, REPOSITORY_FILE, ROOT, SOURCE,
                          digest, main as generate, read_json)

DATA = PRESENTATION
SNAPSHOT = Path(__file__).resolve().with_name("fixtures") / "catalogue-2026-27.json.gz"


def check_session(directory):
    storage = directory / REPOSITORY_FILE
    saved = directory / "saved-courses.json"
    if not storage.is_file() or not (directory / REPORT).is_file():
        raise ValueError("Prepare the presentation first with: python scripts/demo.py generate")
    for file in (storage, saved, directory / SOURCE, directory / REPORT,
                 directory / "reviews.json.lock", directory / "saved-courses.json.lock",
                 directory / "demo-profiles.json", directory / "demo-profiles.json.lock"):
        if file.resolve() != file.absolute():
            raise ValueError(f"Expected a dedicated demo file at {file}")
    report = read_json(directory / REPORT)
    if report.get("kind") != KIND or report.get("repositorySchemaVersion") != 2:
        raise ValueError("Expected a synthetic schema-version-2 dataset.")
    # An interactive save appends entries and rewrites JSON formatting. Verify its original seed rows by value.
    source = read_json(directory / SOURCE)
    if source["kind"] != KIND or digest(directory / SOURCE) != report["files"][SOURCE]:
        raise ValueError("The original synthetic dataset no longer matches its report.")
    native = read_json(storage)
    rows = source["reviews"]
    if (native.get("schemaVersion") != 2 or len(native["reviews"]) < len(rows)
            or any(v2_row(row) != stored for row, stored in zip(rows, native["reviews"]))):
        raise ValueError("Review storage does not contain this presentation's seeded reviews.")


def launch(offline=False, profile=None):
    check_session(ROOT / DATA)
    wrapper = ROOT / ("mvnw.cmd" if os.name == "nt" else "mvnw")
    options = []
    if offline:
        options = ["--offline", "-Dcatalogue.path=scripts/fixtures/catalogue-2026-27.tsv"]
    if profile is not None:
        options.append(f"-Dprofile.id={profile}")
    return subprocess.run([
        str(wrapper), *options, "-q", "compile", "exec:java", "-Dexec.mainClass=ratemycourse.app.Main",
        "-Dreviews.synthetic=true",
        f"-Dreviews.path={DATA.as_posix()}/{REPOSITORY_FILE}",
        f"-Dsavedcourses.path={DATA.as_posix()}/saved-courses.json",
    ], cwd=ROOT).returncode


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("action", choices=("generate", "launch"))
    parser.add_argument("--offline", action="store_true", help="Launch with the bundled full catalogue and cached Maven dependencies")
    parser.add_argument("--profile", help="Start with this profile instead of restoring the last selection")
    args = parser.parse_args()
    if args.action == "generate":
        if args.profile is not None:
            parser.error("--profile applies to launch")
        if args.offline:
            parser.error("generate already works offline; use --offline with launch")
        generate(["--snapshot", str(SNAPSHOT), "--output", str(ROOT / DATA), "--seed", "207", "--repository-v2"])
        return 0
    try:
        return launch(args.offline, args.profile)
    except (OSError, ValueError, KeyError, TypeError) as problem:
        parser.exit(1, f"Demo launch stopped: {problem}\n")


if __name__ == "__main__":
    sys.exit(main())
