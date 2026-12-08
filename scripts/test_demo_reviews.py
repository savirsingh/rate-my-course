"""Offline regression checks for demo storage isolation and catalogue integrity."""
import json
import csv
import gzip
from types import SimpleNamespace
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

import demo
from demo_catalogue import API, CACHE_KIND, fetch, inventory
from demo_reviews import summarize


def record(code, faculties=("artsci",)):
    return {"code": code, "faculties": list(faculties)}


class CatalogueTest(unittest.TestCase):
    def test_validates_page_boundaries_and_snapshot_before_publication(self):
        meta = {"courses": 101, "coverage": {"artsci": 101}}
        pages = [{"page": 1, "page_size": 100, "total": 101,
                  "courses": [record(f"ABC{i:03d}H1") for i in range(100)]},
                 {"page": 2, "page_size": 100, "total": 101, "courses": [record("ABC100H1")]}]
        replies = [meta, [{"id": "artsci", "name": "Arts & Science"}], *pages, meta]
        with patch("demo_catalogue.get_json", side_effect=replies) as api:
            self.assertEqual(101, len(inventory(fetch())[0]))
            self.assertEqual(["/metadata", "/faculties", "/courses?page=1&page_size=100",
                              "/courses?page=2&page_size=100", "/metadata"], [c.args[0] for c in api.call_args_list])
        pages[1]["courses"] = []
        with patch("demo_catalogue.get_json", side_effect=replies), self.assertRaisesRegex(ValueError, "page 2"):
            fetch()

    def test_deduplicates_and_explains_incompatible_codes(self):
        snapshot = {"kind": CACHE_KIND, "api": API, "metadata": {"courses": 3, "coverage": {"a": 2, "b": 1}},
                    "faculties": {"a": "A", "b": "B"}, "records":
                    [record(" csc207h1 ", ["a"]), record("CSC207H1", ["b"]), record("BAD", ["a"])]}
        courses, skipped, duplicates = inventory(snapshot)
        self.assertEqual({"CSC207H1": {"a", "b"}}, courses)
        self.assertEqual({"'BAD'": 1}, skipped)
        self.assertEqual(1, duplicates)


class GeneratorTest(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        # Use a canonical path like the launcher, including on macOS where /var is an alias.
        self.folder = Path(tmp.name).resolve()
        self.cache = self.folder / "catalogue.json"
        codes = ["CSC207H1", "CSC148H1", "MAT136H1", "ANS310Y"]
        self.cache.write_text(json.dumps({"kind": CACHE_KIND, "api": API, "faculties": {"artsci": "Arts & Science"},
            "metadata": {"courses": 4, "coverage": {"artsci": 4}, "generated_utc": "fixture"},
            "records": [record(code) for code in codes]}), encoding="utf-8")

    def generate(self, output, *options, success=True):
        run = subprocess.run([sys.executable, "-B", str(Path(__file__).with_name("demo_reviews.py")),
                              "--cache", str(self.cache), "--output", str(output), *options],
                             capture_output=True, text=True, cwd=self.folder)
        self.assertEqual(success, run.returncode == 0, run.stdout + run.stderr)
        return run.stdout if success else run.stderr

    def test_preview_preserves_each_identity_and_matches_canonical_ratings(self):
        dest = self.folder / "demo"
        self.generate(dest, "--preview-v1", "--major-count", "4")
        canonical = json.loads((dest / "synthetic-reviews.json").read_text())["reviews"]
        preview = json.loads((dest / "reviews.json").read_text())
        self.assertEqual(1, preview["schemaVersion"])
        self.assertEqual(len(canonical), len(preview["reviews"]))
        keys = set()
        for source, native in zip(canonical, preview["reviews"]):
            profile = source.pop("profileId")
            self.assertTrue(profile.startswith("demo-reviewer-"))
            source["comment"] = (f"[Synthetic demo | {profile}] " + source["comment"]).rstrip()
            self.assertEqual(source, native)
            keys.add((profile, source["courseCode"], source["term"]))
        self.assertEqual(len(canonical), len(keys))
        self.assertEqual(4, sum(row["courseCode"] == "CSC207H1" for row in canonical))

    def test_cache_replay_and_explicit_replacement(self):
        dest = self.folder / "demo"
        self.generate(dest)
        original = (dest / "synthetic-reviews.json").read_bytes()
        self.assertFalse((dest / "reviews.json").exists())
        self.assertIn("already exists", self.generate(dest, success=False))
        self.generate(dest, "--replace-demo")
        self.assertEqual(original, (dest / "synthetic-reviews.json").read_bytes())
        backup, = self.folder.glob("demo.backup-*")
        self.assertEqual(original, (backup / "synthetic-reviews.json").read_bytes())

    def test_promoted_course_keeps_its_original_reviews(self):
        before, after = self.folder / "before", self.folder / "after"
        choices = self.folder / "showcase.txt"
        choices.write_text("CSC148H1", encoding="utf-8")
        self.generate(before, "--showcase", str(choices))
        choices.write_text("CSC148H1 +MAT136H1", encoding="utf-8")
        self.generate(after, "--showcase", str(choices))
        baseline = json.loads((before / "synthetic-reviews.json").read_bytes())["reviews"]
        promoted = json.loads((after / "synthetic-reviews.json").read_bytes())["reviews"]
        for code in {r["courseCode"] for r in baseline}:
            old = [r for r in baseline if r["courseCode"] == code]
            new = [r for r in promoted if r["courseCode"] == code]
            self.assertEqual(old, new[:len(old)])
            self.assertEqual(10 if code == "MAT136H1" else len(old), len(new))

    def test_team_command_reproduces_reference_offline(self):
        dest = self.folder / "presentation"
        with patch.object(demo, "DATA", dest), patch.object(sys, "argv", ["demo.py", "generate"]), \
                patch("demo_catalogue.get_json", side_effect=AssertionError("unexpected network call")):
            self.assertEqual(0, demo.main())
        report = json.loads((dest / "report.json").read_bytes())
        self.assertEqual(15585, report["reviews"])
        self.assertEqual({1, 2, 3, 4, 5, 6, 7, 10}, {int(n) for n in report["coursesByReviewCount"]})
        self.assertEqual(71, report["coursesByReviewCount"]["10"])
        self.assertEqual("demo-profile", report["interactiveProfileReserved"])
        expected = {"MAT148H1", "MAT149H1", "MAT158H1", "MAT159H1", "MAT235H1", "MAT236H1"}
        self.assertTrue(expected.issubset(report["showcaseAverages"]))
        self.assertEqual("e04a1d091a44a596c2510ced6e370c287b93861efbdb03a1879ec82ebbdce461",
                         report["files"]["synthetic-reviews.json"]["sha256"])

    def test_native_rows_match_the_entire_reference_dataset(self):
        dest = self.folder / "native"
        with patch.object(demo, "DATA", dest), patch.object(sys, "argv", ["demo.py", "generate"]):
            demo.main()
        source = json.loads((dest / "synthetic-reviews.json").read_bytes())["reviews"]
        document = json.loads((dest / "reviews.json").read_bytes())
        self.assertEqual({"schemaVersion", "reviews"}, set(document))
        self.assertEqual(2, document["schemaVersion"])
        self.assertEqual([dict(r, term=r["term"].lower()) for r in source], document["reviews"])
        profiles = {row["profileId"] for row in document["reviews"]}
        self.assertEqual(240, len(profiles))
        self.assertNotIn("demo-profile", profiles)

    def test_normalized_keys_detect_equivalent_submissions(self):
        row = dict(profileId="demo-reviewer-001", courseCode="CSC207H1", term="Fall 2026",
                   enjoyment=1, difficulty=3, workload=5, comment="")
        alias = dict(row, profileId=" demo-reviewer-001 ", courseCode=" cSc207H1 ", term=" FALL  \t2026 ")
        with self.assertRaisesRegex(ValueError, "Duplicate review"):
            summarize([row, alias], {"CSC207H1": {"artsci"}}, {}, set(), SimpleNamespace(reviewers=2))

    def test_launcher_recognizes_interactive_appends_and_refuses_unrelated_storage(self):
        dest = self.folder / "demo"
        self.generate(dest, "--repository-v2")
        native = dest / "reviews.json"
        doc = json.loads(native.read_bytes())
        doc["reviews"].append(dict(doc["reviews"][0], profileId="demo-profile"))
        native.write_text(json.dumps(doc), encoding="utf-8")
        with patch.object(demo, "DATA", dest), patch("demo.subprocess.run") as run:
            demo.launch()
            run.assert_called_once()
            run.reset_mock()
            native.write_text('{"schemaVersion":2,"reviews":[]}', encoding="utf-8")
            with self.assertRaisesRegex(ValueError, "seeded reviews"):
                demo.launch()
            run.assert_not_called()

    def test_launch_cli_restores_profiles_in_both_modes_unless_explicitly_overridden(self):
        with patch("demo.check_session"), patch("demo.subprocess.run") as run:
            for offline in (False, True):
                for profile in (None, "Lucas Smith"):
                    args = ["demo.py", "launch"]
                    if offline:
                        args.append("--offline")
                    if profile is not None:
                        args.extend(["--profile", profile])
                    with self.subTest(offline=offline, profile=profile), patch.object(sys, "argv", args):
                        demo.main()
                        command = run.call_args.args[0]
                        overrides = [arg for arg in command if arg.startswith("-Dprofile.id=")]
                        self.assertEqual([] if profile is None else [f"-Dprofile.id={profile}"], overrides)
                        self.assertIn("-Dreviews.synthetic=true", command)
                        self.assertEqual(offline, "--offline" in command)
                        self.assertEqual(offline, "-Dcatalogue.path=scripts/fixtures/catalogue-2026-27.tsv" in command)

    def test_full_offline_catalogue_matches_pinned_inventory(self):
        with gzip.open(demo.SNAPSHOT, "rt", encoding="utf-8") as file:
            expected = inventory(json.load(file))[0]
        with demo.SNAPSHOT.with_suffix("").with_suffix(".tsv").open(encoding="utf-8", newline="") as file:
            tsv = csv.DictReader(file, delimiter="\t", quoting=csv.QUOTE_NONE)
            self.assertEqual(["code", "name", "faculty", "credits", "source_url"], tsv.fieldnames)
            rows = list(tsv)
        self.assertEqual(len(expected), len(rows))
        self.assertEqual(set(expected), {r["code"] for r in rows})
        self.assertTrue(all(row["name"] and row["faculty"] and row["source_url"] for row in rows))

    def test_modified_demo_and_unrelated_storage_survive_replacement(self):
        dest = self.folder / "demo"
        self.generate(dest, "--preview-v1")
        preview = dest / "reviews.json"
        preview.write_text("interactive session", encoding="utf-8")
        self.assertIn("changed", self.generate(dest, "--replace-demo", success=False))
        self.assertEqual("interactive session", preview.read_text())
        genuine = self.folder / "real"
        genuine.mkdir()
        (genuine / "reviews.json").write_text("genuine", encoding="utf-8")
        self.generate(genuine, "--replace-demo", success=False)
        self.assertEqual("genuine", (genuine / "reviews.json").read_text())


if __name__ == "__main__":
    unittest.main()
