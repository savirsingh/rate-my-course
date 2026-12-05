# UC4 integration verification

The integration branch starts at main `7a9da83`, after PR #10 was merged. Java 11.0.32.1 and Maven 3.9.16 are used.

## Automated checks

`mvn clean verify` passes all **254 tests**, with zero failures, errors, skips, and Checkstyle violations.
The 239 existing tests are preserved. Fifteen added cases cover controller requests, presenter formatting, immutable
observable snapshots and listener removal, saving from UC1, duplicate prevention, saved order, loading/removal, rebuilding
the configured application, profile separation, catalog outages and missing/blank metadata, damaged storage and recovery,
unexpected worker failures, reattachment, and navigation through all four cards.

Persistence tests use JUnit temporary directories. Deterministic latch tests block either storage or the catalog while
asserting that work runs off the EDT and that navigation and a queued UC1 save still work. Removal tests prohibit all
catalog access after loading, proving that confirmed removal does not trigger a metadata lookup.
Existing HTTP tests exercise the shared adapter against loopback servers; the acceptance suite does not depend on the live API.

## GUI captures

These images paint the actual assembled Swing components at 1100 × 560 with the offline demo catalog. They are automated
component captures, without native window chrome. They are not evidence of a completed manual desktop smoke test.
The capture tool saves to `target/uc4-captures`, with fresh isolated runtime data for each run:

```sh
mvn -q test-compile exec:java "-Dexec.mainClass=ratemycourse.app.SavedCoursesCapture" "-Dexec.classpathScope=test"
```

Select CSC207H1 in UC1 and save it:

![UC1 inspection and Save selected course](images/uc4-search-save.png)

The shared UC4 card shows confirmation and available official information:

![Saved course information](images/uc4-saved-courses.png)

A new assembly reads the same stored reference while catalog lookups fail:

![Saved reference retained during catalog outage](images/uc4-metadata-unavailable.png)

## Manual desktop walkthrough — passed

On **December 5, 2026**, the repository user manually completed all eight steps below and reported that they passed without
unexpected errors. This is user-performed desktop verification; Codex's desktop-control tools remained unavailable.
The user also supplied the expected storage-error message after deliberately corrupting the test JSON, confirming that
the application reported the error without crashing, then confirmed completion of the full walkthrough including recovery.

| Step | Check | User-reported result |
|---|---|---|
| 1 | UC1 inspection, Save selected course, UC4 confirmation and metadata | Passed |
| 2 | Duplicate prevention and saved-course order | Passed |
| 3 | UC2 review submission and confirmation | Passed |
| 4 | UC3 review counts/averages and navigation through all four screens | Passed |
| 5 | Saved-course/review persistence and removal surviving restart | Passed |
| 6 | Separate saved lists for different demo profiles | Passed |
| 7 | Retained references, removal, and responsive navigation during an API outage | Passed |
| 8 | Clear storage errors without a crash, followed by backup restoration and recovery | Passed |

The initial restart attempt selected a new timestamped test directory, which correctly appeared empty. Reusing the
original directory restored access to both saved references and the review. For persistence checks, keep the same
`savedcourses.path`, `reviews.path`, and `profile.id` across launches; do not regenerate a timestamped directory.

### Reproduce the walkthrough

Use JDK 11 and create `target/manual-uc4` first. Run the following command twice with the same files:

```sh
mvn -q compile exec:java "-Dexec.mainClass=ratemycourse.app.Main" "-Dcatalogue.mode=demo" "-Dprofile.id=demo-profile" "-Dsavedcourses.path=target/manual-uc4/saved.json" "-Dreviews.path=target/manual-uc4/reviews.json"
```

1. **Find courses:** select CSC207H1, inspect its metadata, and click **Save selected course**. Check that UC4 opens and
   confirms the save. Select the saved row and inspect its faculty, credits fallback, and official listing.
2. Save CSC207H1 again. Check the duplicate message and that the list still has one row. Add MAT137Y1 and check the order.
3. **Submit review:** enter CSC207H1, Fall 2026, ratings 5/2/1, and submit. Wait for confirmation.
4. **Compare courses:** compare CSC207H1 and MAT137Y1. Check one review with averages 5.00/2.00/1.00 for CSC207H1 and zero
   reviews for MAT137Y1. Move through all four navigation buttons. Check that fields and saved selection remain usable.
5. Close the window and relaunch with the same command. Open Saved courses and verify the order and metadata. Compare
   the same pair to verify review persistence. Remove MAT137Y1, restart, and verify it stays removed.
6. Launch again with `-Dprofile.id=another-demo-profile` and the same files. The saved list should be empty. Save or remove
   courses there, then return to `demo-profile` and verify that its references were unaffected.
7. For the outage check, use the saved file with HTTP mode (omit `catalogue.mode=demo`) and
   `-Dcatalogue.api=http://127.0.0.1:1`. Open Saved courses. Stored references should remain visible as unavailable and
   removable. Navigate away during a request and check that the window remains responsive.
8. With the app closed, copy the temporary saved file as a backup, replace its contents with invalid JSON, then reopen.
   Refresh, save, and remove should report storage errors. Restore the backup and refresh to recover. An empty profile
   should display **No saved courses**, with Remove disabled until a row is selected.

## Remaining limitations and integration points

- The original blueprint is absent from the checkout. UC1's Save placement and the provisional `demo-profile` default
  require confirmation against it. `-Dprofile.id` chooses a UC4 profile per launch; there is no shared selector.
- UC2 still stores unattributed reviews. Coordinate author IDs, migration, and one-review-per-profile/course/term with
  its owner before introducing shared identity. This work adds no authentication system.
- The existing saved-course repository requires an existing parent directory and provides synchronization within one
  instance, not across JVMs or sync services. Its schema and atomic replacement behavior are unchanged.
- Catalog lookups during load run sequentially on a background worker. A slow catalog delays UC4 controls until that
  request finishes; shared navigation remains responsive. Removal itself never calls the catalog.
- Likely merge conflicts: `AppBuilder`, `ViewManagerModel.Screen`, UC1 `CourseBrowser`, and architecture documentation.
  The PR is based on merged persistent-review wiring and keeps UC2/UC3 submission-refresh behavior intact.
