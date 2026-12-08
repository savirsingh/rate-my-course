# Full-catalogue review demonstration

The dataset contains fictional comments, ratings and reviewer IDs for real catalogue codes. Use it for UC2 submission and UC3 comparison during the presentation. The synthetic ratings do not describe students, faculty members or actual course experiences.

## Group quick start

From the repository root, use Python 3.9+ to generate the presentation fixture once. If your system calls Python 3 `python3`, use that spelling for both commands.

```sh
python scripts/demo.py generate
python scripts/demo.py launch
```

Generation uses seed 207 and the checked-in, read-only course inventory from the full November 23, 2026 API snapshot. It runs offline and writes the canonical source, native v2 review repository and report to `.demo-data/2026-27/`. Subsequent launches reuse that directory, including interactive submissions. This directory is Git-ignored and persists across Maven clean operations. Launch verifies the original synthetic rows before opening storage. A second generation into the same directory requires explicit replacement. A directory with interactive changes is protected even from that replacement.

Launch requires JDK 11 on PATH or via JAVA_HOME. A separate Maven installation is optional. The repository's Apache Maven Wrapper selects the Windows or POSIX launcher and obtains Maven 3.9.9. The first build needs internet access for Maven and its dependencies. The Swing app browses the **live UofT catalogue**. Its window title and UC3 review source both display **Synthetic demonstration reviews**. The launcher directs review and saved-course writes into the presentation directory and stores selectable profiles there in `demo-profiles.json`. The first launch selects `demo-profile`. Later launches restore the last selection. To repeat the walkthrough as its original profile, run `python scripts/demo.py launch --profile demo-profile`. [Apache Maven Wrapper](https://maven.apache.org/tools/wrapper/index.html)

Compare **CSC207H1** and **PSY100H1**. Both start with ten reviews. Submit **5** for enjoyment, **2** for difficulty and **1** for workload on CSC207H1 for Fall 2026. The count becomes **11** and the averages become **3.91**, **4.27** and **2.09**. Restart with the same launch command to see the saved result.

To demonstrate duplicate handling, try again as `demo-profile` with a differently capitalized course code and extra spaces in the same term. The app reports the duplicate. Select a second profile with **Use profile**, then submit **3 / 4 / 3** for that course and term. On returning to comparison, CSC207H1 refreshes to **12** reviews with **3.83 / 4.25 / 2.17**. PSY100H1 stays at **10** with **4.70 / 2.00 / 1.80**.

### Offline presentation

If Render is unavailable, reopen the same session with the full pinned catalogue.

```sh
python scripts/demo.py launch --offline
```

Run the normal launch once while online to cache Maven, its build plugins and dependencies. Offline launch uses Maven offline mode and the existing TSV catalogue adapter. The fallback contains all 6,497 codes, course titles, primary faculties, available credit values and primary calendar links from the same API snapshot as the generator. The comparison header displays the local TSV catalogue source and the synthetic review indicator. Live API updates are available with the regular launch command.

## Generator inputs and storage

The pinned, 19,651-byte gzip file contains course codes, faculty memberships and catalogue metadata. The seed, showcase configuration and this input reproduce the presentation even after the API advances. For a new catalogue, the lower-level command below downloads the complete live listing (or reuses its validated local cache). It writes to a separate output directory.

```sh
python scripts/demo_reviews.py --seed 207 --repository-v2 --output .demo-data/latest
```

The downloader retrieves up to 100 courses per page, checks page lengths and faculty totals, and retries transient failures and Render cold starts. Cross-listed courses receive one set of reviews. The default live cache and presentation files are in the ignored `.demo-data/` directory.

## Native review storage

`reviews.json` follows the strict v2 format merged in PR #13. Its two top-level fields are the integer `schemaVersion` (2) and the `reviews` array. Every row has string fields `profileId`, `courseCode`, `term` and `comment`, plus integer `enjoyment`, `difficulty` and `workload` ratings. A missing fictional comment is stored as an empty string. The app uses the native profile field for duplicate detection.

For the generator's ASCII inputs, the exporter strips profile IDs while preserving case, strips and uppercases course codes, and strips, collapses whitespace and lowercases terms. The generator checks uniqueness on that normalized triple. The canonical file retains the original term spelling and every original comment and reviewer ID. The 240 generated IDs run from `demo-reviewer-001` through `demo-reviewer-240`. `demo-profile` is reserved for the live walkthrough. [Merged repository implementation](../src/main/java/ratemycourse/dataaccess/JsonReviewRepository.java) · [Repository tests](../src/test/java/ratemycourse/dataaccess/JsonReviewRepositoryTest.java)

| Option | Effect |
|---|---|
| `--output DIRECTORY` | Choose a separate generated dataset directory. A new location preserves earlier interactive sessions. |
| `--snapshot PATH` | Read a fixed catalogue input (.json or .json.gz) offline. |
| `--cache PATH` | Read or create a validated catalogue snapshot. The default is `.demo-data/cache/catalogue.json`. |
| `--refresh-cache` | Fetch a fresh snapshot before generation. |
| `--repository-v2` | Emit the native author-aware repository alongside the canonical source. |
| `--seed INTEGER` | The same seed, inputs and Python version reproduce the same review files. The reference run used Python 3.14. |
| `--typical-counts MIN MAX`, `--common-counts MIN MAX`, `--major-count N` | Set counts in the three tiers. Defaults are 1–3, 4–7 and 10. |
| `--showcase FILE` | Supply whitespace-separated course codes, with optional `#` line comments. A `+` prefix promotes a course while retaining its original seeded reviews up to the target count. The report lists missing codes. |
| `--reviewers N` | Set the size of the fictional reviewer pool. Each course samples distinct reviewers. |
| `--replace-demo` | Explicitly archive and replace a pristine generated directory. Changes to review bytes or unexpected files cause a refusal. |

To try a different seed while preserving the prepared presentation, choose a fresh output directory.

```sh
python scripts/demo_reviews.py --repository-v2 --seed 208 --snapshot scripts/fixtures/catalogue-2026-27.json.gz --output .demo-data/alternate
```

## Reference dataset

The snapshot generated on November 23, 2026 contains **6,497 distinct courses**. The generator retrieved 65 course pages and populated **100%** of the catalogue with **15,585 reviews from 240 synthetic reviewers**. Every code matched the application's pattern, including medicine codes without a campus digit. There were zero normalized duplicates, invalid codes, out-of-range ratings or duplicate profile/course/term combinations.

| Faculty | Courses | Faculty | Courses |
|---|---:|---|---:|
| Arts & Science | 5,368 | Engineering | 557 |
| Music | 327 | Daniels / Architecture | 124 |
| Kinesiology | 107 | Information | 22 |
| Medicine | 21 | Nursing | 16 |

Faculty counts include cross-listed courses. Of the distinct codes, 5,870 received typical counts, 556 received common counts and 71 received ten reviews. Common courses are a seeded selection of first- and second-year codes. Showcase choices and rating tendencies are illustrative.

| Reviews per course | 1 | 2 | 3 | 4 | 5 | 6 | 7 | 10 |
|---|---:|---:|---:|---:|---:|---:|---:|---:|
| Courses | 1,925 | 1,927 | 2,018 | 141 | 142 | 143 | 130 | 71 |

| Rating | 1 | 2 | 3 | 4 | 5 |
|---|---:|---:|---:|---:|---:|
| Enjoyment | 2,125 | 2,541 | 3,150 | 3,078 | 4,691 |
| Difficulty | 2,114 | 2,874 | 3,503 | 3,448 | 3,646 |
| Workload | 3,473 | 2,677 | 3,168 | 2,778 | 3,489 |

| Showcase course | Enjoyment | Difficulty | Workload |
|---|---:|---:|---:|
| CSC207H1 | 3.80 | 4.50 | 2.20 |
| PSY100H1 | 4.70 | 2.00 | 1.80 |
| APS105H1 | 4.40 | 3.70 | 4.00 |
| MAT237Y1 | 4.50 | 4.00 | 4.50 |
| INF301H1 | 1.50 | 4.20 | 4.50 |
| CMU110H1 | 3.20 | 2.80 | 2.30 |

The November snapshot has all six half-courses below. Each has ten fictional reviews in the revised fixture. All 15,548 earlier review rows are preserved, and the five newly promoted courses account for 37 additional reviews. MAT235H1 already had ten. The calendar identifies the corresponding previous course numbers. [UofT Arts & Science mathematics calendar](https://artsci.calendar.utoronto.ca/section/Mathematics)

| Previous full-year course | Current half-courses |
|---|---|
| MAT137Y1 | MAT148H1 and MAT149H1 |
| MAT157Y1 | MAT158H1 and MAT159H1 |
| MAT235Y1 | MAT235H1 and MAT236H1 |

The report in `.demo-data/2026-27/report.json` includes all 71 showcase averages, file hashes, exclusions and distributions. The author-bearing source occupies **2,721,850 bytes** and its SHA-256 is `e04a1d091a44a596c2510ced6e370c287b93861efbdb03a1879ec82ebbdce461`. The native v2 file occupies **2,721,827 bytes** and its SHA-256 is `8ab0f44f75f32bfa3bfb13a12022300de3a22832b3f1c492c536dd4c55d177ea`. [Showcase configuration](../scripts/demo_showcase.txt) · [Live course API](https://unofficial-uoft-course-api-26-27.onrender.com/docs)

## Verification

```sh
python -B -m unittest discover -s scripts -p "test_demo*.py" -v
./mvnw verify
```

Use `.\mvnw.cmd verify` in PowerShell. The generator suite checks the pinned dataset hash, promotion of existing reviews, author preservation, offline replay, catalogue integrity and protection of changed or unrelated storage. The Java 11 suite exercises UC2, UC3 and the application's persistence and Swing components.

The full-size verification used a disposable copy. The baseline comparison, first save, normalized duplicate rejection, second-profile save and both automatic refreshes ran through the real Swing controls. A separate JVM reopened the saved file with the offline catalogue. All 15,585 original v2 rows survived the Java rewrite, and the two additional rows retained their distinct native profile IDs.

| Measured action | Wall time |
|---|---:|
| Initial live comparison | 740 ms |
| First save / automatic comparison refresh | 274 ms / 482 ms |
| Duplicate rejection | 176 ms |
| Second-profile save / automatic comparison refresh | 236 ms / 389 ms |
| Comparison after restart with the offline catalogue | 363 ms |

The longest measured Swing event-thread probe was 167 ms during the first comparison. Probes during saves and automatic refreshes peaked at 44 ms. These are single-run Windows measurements with JDK 11 and a warm live API. Render cold starts and first-time dependency downloads can take longer.
