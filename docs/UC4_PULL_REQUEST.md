## Implementation

Students can save a selected UC1 search result, manage their ordered saved list in the shared Swing window, inspect
available course information, and remove references even when the course catalog is unavailable. Duplicate saves are
successful no-ops. Saved references survive an application restart and remain separate per demo profile.

## Files changed

- `interfaceadapter/savedcourses`: controller, presenter, and immutable observable view model/state.
- `view/SavedCoursesView.java`: save, load, inspect, remove, background workers, and queued saves from UC1.
- `view/CourseBrowser.java`: selected-course Save action supplied by AppBuilder.
- `app/AppBuilder.java`, `interfaceadapter/ViewManagerModel.java`: shared catalog, JSON repository, navigation registration.
- `usecase/savedcourses/SavedCourseItemData.java`, `SavedCoursesInteractor.java`: project available faculty, credits,
  and official links through the existing load output contract; preserve the original constructor and metadata statuses.
- `.gitignore`: exclude default saved-course runtime data.
- New UC4 integration/presentation tests and optional `SavedCoursesCapture` evidence tool.
- README, architecture class/sequence UML, verification walkthrough, and three GUI captures.

## Clean Architecture

Reuse Lucas's existing entities, interactor, input/output boundaries, and JSON DAO. The controller packages the configured
profile and raw code. Use-case/entity rules own validation, normalization, catalog checks, duplicate prevention, and ordered
membership. The presenter formats confirmations, errors, and metadata into immutable observable state. Views know only
controllers and view models. AppBuilder injects the existing shared CourseCatalog; no separate API client or entry point.
All UC4 file/network operations run in SwingWorker background threads. Rendering and queued UI actions run on the EDT.
Confirmed removal updates the display without reloading catalog metadata.

## Verification

- `mvn clean verify`, Java 11.0.32.1 / Maven 3.9.16: **254 tests**, zero failures/errors/skips, zero Checkstyle violations.
- Preserve all 239 existing tests; add 15 UC4 cases including restart, profile isolation, duplicates/order, missing metadata,
  catalog/storage failures, listener updates, reattachment, and all-card navigation during blocked storage/network work.
- Temporary directories isolate persistence tests. HTTP adapter tests use loopback fixtures.
- Automated captures exercise actual assembled Swing components and a fresh repository with failing metadata lookups.
- **Manual desktop smoke test passed on December 5, 2026:** the repository user completed all eight walkthrough steps
  and reported no unexpected errors, including persistence/removal after restart, profile separation, API outage handling,
  and storage-error recovery. This was user-performed verification; Codex's desktop-control tools remained unavailable.

## GUI screenshots

Automated component captures, without native window chrome:

![UC1 Save action](images/uc4-search-save.png)
![UC4 saved information](images/uc4-saved-courses.png)
![Retained reference during an outage](images/uc4-metadata-unavailable.png)

## Manual testing

Follow [the complete four-use-case walkthrough](UC4_VERIFICATION.md), including a restart, another profile, catalog outage,
and storage recovery. Run `Main` through Maven with the offline catalog and isolated saved/review files. Select CSC207H1
in UC1, save it twice, add MAT137Y1, submit a CSC207H1 review in UC2, verify its ratings in UC3, then remove and restart.

## Limitations and conflicts

The original blueprint is absent. Confirm UC1 button placement and provisional `demo-profile` naming against it.
`-Dprofile.id` selects UC4 identity per launch; no shared selector/authentication is introduced. UC2 reviews still lack
authors, so coordinate that migration and uniqueness rule with Carey. The existing JSON saved-course DAO requires its
parent directory to exist and synchronizes one instance only. Slow metadata loads delay UC4 operation buttons while
navigation stays responsive. Potential conflicts: AppBuilder, navigation enum, CourseBrowser, architecture documentation.
Based on main `7a9da83`, after PR #10. Manual verification is complete; the PR is ready for team review.
