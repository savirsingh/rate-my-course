# Rate My Course architecture

One Swing window hosts **Find courses** (Savir, UC1), **Submit review** (Carey, UC2), **Compare courses** (Jimmy, UC3),
and **Saved courses** (Lucas, UC4). All four use the same catalog. UC2 and UC3 also share the local review file.
UC4 uses its existing JSON repository for profile-specific saved references. The standalone UC3 terminal demo uses its
own fictional in-memory ratings. [Launch instructions and persistence walkthrough](../README.md)

## Saved courses in the shared application

The UC4 GUI integration starts from `7a9da83`, including merged PR #10. It reuses `SavedCoursesInteractor`, all three
input operations and their output boundary, `SavedCourseList`, and `JsonSavedCourseRepository`.
`AppBuilder.configured()` constructs one saved-course repository at `savedcourses.path` (default `saved-courses.json`)
and passes the existing shared `CourseCatalog` to UC4. The explicit injection constructor also accepts a repository and
profile for tests. The original six-argument builder constructor remains compatible and supplies in-memory UC4 storage.

`SavedCoursesController` packages raw values with the configured profile. Validation, normalization, duplicate prevention,
catalog verification, and ordered membership remain in the existing interactor/entity. `SavedCourseItemData` now also
carries faculty, optional credits, and official links as immutable plain output data. It keeps the original constructor.
`SavedCoursesPresenter` formats rows, missing metadata, confirmations, and typed failures, then replaces observable,
immutable `SavedCoursesViewModel.State` snapshots. The Swing card only knows its controller and view model.

`Screen.SAVED_COURSES` is registered through the same `ViewManager` as UC1–UC3. UC1 receives a selected-code callback
from AppBuilder; its **Save selected course** button invokes the UC4 card's asynchronous action and shared navigation.
The browser never accesses storage. This placement follows the existing inspection workflow provisionally: the original
project blueprint is absent from the repository and was not available during implementation.

All UC4 controller calls run in `SwingWorker.doInBackground()`, including file reads/writes and metadata lookups. The card
serializes its requests and disables its operation buttons while busy. Navigation stays available. Saves requested from
UC1 during an in-flight UC4 request are queued on the EDT and executed in order afterward. Model notifications occur on
the calling thread; the view schedules rendering on the EDT, reads the latest snapshot, and removes its listener when
detached. Reattachment renders any result completed while detached.

A successful save is followed by a background load for current metadata. Confirmed removal filters the display snapshot
without a catalog call or automatic metadata reload. Missing or unavailable metadata never removes a stored reference.
Storage failures keep the previous display snapshot and show an explicit error; Refresh retries. Unexpected worker
failures restore the controls and advise checking storage before retrying, because a mutation may already have completed.

The existing JSON DAO requires the configured file's parent directory to exist. Missing files mean empty storage. It
validates the entire version-1 document and atomically replaces it after a mutation. It synchronizes one DAO instance;
multiple application processes or sync services are outside that guarantee. This integration does not change its schema,
locking guarantees, or error behavior. Default runtime files and temporary siblings are ignored by Git.

### Persistent local profiles

At startup, `AppBuilder` asks `ManageProfiles` to restore the directory before constructing the Swing window.
A valid explicit `profile.id` takes precedence over the stored `lastActiveProfile`. A fresh directory starts at
`demo-profile`. Both Python demo launch modes set `profile.id` only when the caller supplies `--profile`.

`ManageProfiles` reads saved-course owners and attributed review authors through the `ProfileNameSource` gateway.
It merges recovered names with the registry. `ProfileDirectory` trims names, preserves case, and reserves exactly
`demo-reviewer-001` through `demo-reviewer-240`. Those reviews still contribute to course statistics. If one legacy
source is unreadable, recovery continues with the other source and the toolbar displays the error.

`JsonProfileRepository` implements the `ProfileRepository` gateway. Its version-1 JSON contains a `profiles` array
and a `lastActiveProfile` string. Normal storage defaults to `profiles.json` in the working directory. Both demo
catalogue modes use `.demo-data/2026-27/demo-profiles.json`. With custom data paths the registry sits beside the
review file, or beside the saved-course file when only that path is configured. The builder avoids filename collisions.

Clicking **Use profile** sends the selection to a background worker. The repository locks the registry, rereads and
validates its contents, merges names, and atomically replaces the file with a completed temporary sibling. The toolbar
publishes the new `ActiveProfile` only after success. A failed write keeps the previous selection and displays an error.
Profile selection and recovery leave review and saved-course files untouched.

Review JSON schema version 2 stores `profileId` on each review. Version 1 documents remain unchanged on read and migrate only
on the next accepted write; migration preserves their rows with an empty author ID. Those ratings remain in UC3 statistics and
are never attributed to an active profile. Version 2 files require an author field, where an empty value means legacy data.
Malformed and unsupported files fail without being replaced. Accepted writes retain the atomic file replacement and locking
behavior. A profile can save only one review for a normalized course and term; the repository checks and appends under the same
lock. Duplicate attempts return a structured outcome and do not enter UC3 data.

### UC4 runtime UML

```mermaid
sequenceDiagram
    actor Student
    participant Search as UC1 CourseBrowser
    participant View as SavedCoursesView
    participant C as SavedCoursesController
    participant I as SavedCoursesInteractor
    participant Catalog as Shared CourseCatalog
    participant Repo as JsonSavedCourseRepository
    participant P as SavedCoursesPresenter
    participant VM as SavedCoursesViewModel
    Student->>Search: Select course and Save selected course
    Search->>View: Selected code callback; navigate through shared model
    View->>C: Background worker: save(code)
    C->>I: save(profile, code)
    I->>Repo: load(profile)
    opt New reference
        I->>Catalog: findByCode(code)
        I->>Repo: addIfAbsent(profile, code)
    end
    I->>P: presentSave(confirmed outcome)
    P->>VM: Publish immutable state
    View->>C: Background load for metadata
    C->>I: load(profile)
    I->>Repo: load(profile)
    I->>Catalog: Optional metadata per saved reference
    I->>P: presentLoad(ordered references, including missing metadata)
    P->>VM: Publish formatted rows
    VM-->>View: EDT render of latest state
    Student->>View: Remove selected course
    View->>C: Background worker: remove(code)
    C->>I: remove(profile, code)
    I->>Repo: removeIfPresent(profile, code)
    I->>P: presentRemove(confirmed outcome)
    P->>VM: Publish remaining rows without API access
    VM-->>View: EDT render
```

[UC4 verification, screenshots, and manual instructions](UC4_VERIFICATION.md)

## Persistent reviews in the Swing application

`AppBuilder.configured()` constructs one `JsonReviewRepository` for the selected catalog, including offline demo mode. It injects that object into `SubmitReviewInteractor` as `ReviewSubmissionRepository` and into `CompareCoursesInteractor` as `ReviewRepository`. UC2 validates the form, checks the catalog, and confirms submission only after the repository saves it. UC3 reads the three ratings through its existing `Review` entity and computes counts and means. Its presenter formats them for display. The interactors, entities, and Swing panels have no file or JSON dependencies.

`ActiveProfile` supplies the current local identity to the shared toolbar, UC2, and UC4. UC2 and UC4 snapshot the profile ID on the event-dispatch thread before starting background work. UC4 ignores results belonging to a profile that is no longer active, clears the previous list, and reloads after switching. UC3 continues reading every review regardless of author.

### File format and failure behavior

The default file is `reviews.json` in the application's working directory. The JVM property `reviews.path` selects a different file. Reads of a missing file return zero reviews. The first save creates any missing parent directories and the file. A valid empty file contains `{"schemaVersion":2,"reviews":[]}`. A zero-byte or whitespace-only file is a storage error because it can also be a truncated write.

A version 1 file with one submission looks like this.

```json
{
  "schemaVersion": 1,
  "reviews": [
    {
      "courseCode": "CSC207H1",
      "term": "Fall 2026",
      "enjoyment": 5,
      "difficulty": 2,
      "workload": 1,
      "comment": "The labs helped me understand the lectures."
    }
  ]
}
```

Version 1 rows remain readable without a `profileId`; they become explicitly unattributed entries (`profileId: ""`) only when a later successful write migrates the whole file to version 2. Reading alone does not rewrite the file. Legacy ratings remain part of UC3 totals. They are never assigned to the current profile and do not block a known author's unique review. Version 2 requires `profileId` on every row; an empty string means legacy/unattributed.

Each accepted save appends one submission in order. Course codes are stripped and uppercased with `Locale.ROOT`. Terms are trimmed, internal whitespace is collapsed, and comparison uses lowercase `Locale.ROOT`; the normalized term is stored. One author may submit only once per normalized course and term. Different authors and different terms remain allowed. Duplicate-check and append occur in the same locked repository operation. The three ratings are integers from 1 to 5. Comments may be empty. The catalog mode selects the source of course metadata. Only student submissions populate the review file.

The DAO uses the project's existing Gson library and the strict UTF-8, versioned JSON convention from the saved-course DAO. Before appending, it validates the entire file, including required fields, types, duplicate keys, and supported schema versions 1 and 2. Unsupported or malformed files are never replaced. It writes a temporary sibling and atomically replaces the destination. A stable sibling lock file (by default `reviews.json.lock`) and JVM lock serialize application writers across processes and threads. Readers see complete documents. An unsupported atomic move, invalid document, or I/O failure raises `DataAccessException`. UC2 reports a failed save and retains the form. UC3 displays **Unavailable** for a failed read.

### Refresh after submission

`AppBuilder` observes the UC2 view model's success state and the navigation model's active screen. A confirmed save marks the last comparison for refresh on the Swing event-dispatch thread. Returning to UC3 runs that pair through the existing controller on a `SwingWorker`. If UC3 is already active, it refreshes there. A save during an in-flight comparison schedules one more read before displaying the result. Multiple saves while away need only one refresh. The two input fields retain the student's text, including edits made after the previous comparison.

The panel clears both old columns while loading. A catalog or worker failure replaces the previous comparison with an error. A review read failure keeps the course metadata and marks its statistics unavailable through the existing presenter. The views communicate only with their controllers and observable state.

### Demo profiles and uniqueness

The review submission repository now returns a structured `SAVED` or `DUPLICATE` result from its atomic `saveIfUnique` operation. The interactor forwards duplicate status through `SubmitReviewOutputData`; the presenter displays a clear message and UC3 receives no extra row. `ReviewRepository` and the rating-only `Review` entity are unchanged, so UC3 aggregation remains across all profiles.

## Initial audit

The original clean checkout was Jimmy's UC3 branch at `bec8776`. The local `main` reference was behind the team repository. The foundation branch starts at shared `main` commit `a5a6b62`, which already includes the following contributions.

| Area | What existed at the shared base | Integration consequence |
|---|---|---|
| UC1 | Search controller, input/output boundaries, interactor, presenter, immutable view state, Swing browser, search/pagination tests | Reuse the whole engine. Its browser owned a top-level frame, so it needed to become a panel to share navigation. |
| UC2 | Default-package `SubmitReviewExample` builds a form with term, three ratings and comment | The form has no submit action, storage contract or interactor. Keep it runnable while Carey develops the feature. |
| UC3 | Complete comparison engine, fake-friendly gateways, observable view model, console renderer and tests | Add a Swing subscriber and share the controller assembly. Keep the existing validation, summaries, presentation and console entry point. |
| UC4 | Standalone `use_case.save_course.SaveCourseInputData` outside the application root | Lucas's later branch removes this draft and supplies the replacement contracts, engine and storage. Leave this path to Lucas. |
| Shared data | One `Course`, one `Review`, one HTTP client implementing both search and exact lookup, a search-only TSV adapter and an in-memory demo review reader | Reuse both catalog interfaces and extend the TSV adapter with exact lookup so an offline search and comparison see the same data. |

The UC1 and UC3 entity/use-case imports already respected the Dependency Rule. The main gaps were independent launchers, a single-screen Swing frame, and no shared navigation or application builder. UC1's `CourseData` adds derived subject and year for search output. UC3's `ComparisonOutput.Column` is also an output projection. Neither defines another catalog entity. The same-named UC4 input types belong to different branch snapshots.

**Merge-sensitive paths.** Savir owns the search presenter and browser, so their changes here are limited to integration with the shared window. The shared catalog, entity constructors, gateway signatures and use-case package names are used by multiple branches. Lucas's branch edits a separate set of files at the audited commits. Future screen registration is the likely shared edit point in `AppBuilder.build()` and `ViewManagerModel.Screen`.

## Foundation package map

Paths below are relative to `src/main/java`. The team already uses the compact spellings `dataaccess`, `interfaceadapter` and `usecase` for the course layers `data_access`, `interface_adapter` and `use_case`. Keeping those names preserves imports in Savir's, Jimmy's and Lucas's code.

| Package at shared base | After the foundation integration |
|---|---|
| `ratemycourse.app` — two independent launchers | `Main` opens the shared window. `AppBuilder` wires both engines. `CompareCoursesMain` launches the console. |
| `ratemycourse.entity` | Shared `Course` and `Review`. |
| `ratemycourse.usecase.{search,compare,gateway}` | Same two engines and their inner-layer data access interfaces. |
| `ratemycourse.dataaccess` | Same HTTP, TSV and demo review implementations. HTTP and TSV each support both catalog interfaces. |
| `ratemycourse.interfaceadapter.{search,compare}` | Same feature adapters plus `ratemycourse.interfaceadapter.ViewManagerModel` for navigation. |
| `ratemycourse.view` — UC1 frame | UC1 search panel, UC3 comparison panel and shared `ViewManager`. |
| `ratemycourse.console` | Existing terminal input and table rendering. |
| Default package and `use_case.save_course` | Carey's standalone prototype and Lucas's early input class, respectively. |

## Project-wide class diagram

Arrows point from a class to a type it uses. A dashed line ending in a triangle means “implements.” The diagram groups representative classes by package. The boundary data objects for UC3 appear in the runtime diagram below.

```mermaid
classDiagram
    namespace app {
        class Main
        class AppBuilder
        class CompareCoursesMain
    }
    namespace view {
        class ViewManager
        class CourseBrowser
        class CompareCoursesView
        class SubmitReviewView
        class SavedCoursesView
    }
    namespace console {
        class ComparisonConsole
    }
    namespace interfaceadapter {
        class ViewManagerModel
        class SearchController
        class SearchPresenter
        class SearchViewModel
        class CompareCoursesController
        class CompareCoursesPresenter
        class CompareCoursesViewModel
        class SubmitReviewController
        class SubmitReviewPresenter
        class SubmitReviewViewModel
        class SavedCoursesController
        class SavedCoursesPresenter
        class SavedCoursesViewModel
    }
    namespace usecase {
        class SearchInputBoundary
        class SearchCourses
        class SearchOutputBoundary
        class CompareCourses
        class CompareCoursesInteractor
        class CompareCoursesOutputBoundary
        class CourseSearchCatalog
        class CourseCatalog
        class ReviewRepository
        class ReviewSubmissionRepository
        class SubmitReviewInputBoundary
        class SubmitReviewInteractor
        class SubmitReviewOutputBoundary
        class SavedCoursesInputBoundary
        class SavedCoursesInteractor
        class SavedCoursesOutputBoundary
        class SavedCourseRepository
    }
    namespace dataaccess {
        class HttpCourseCatalog
        class TsvCourseCatalogue
        class DemoReviewRepository
        class JsonReviewRepository
        class JsonSavedCourseRepository
    }
    namespace entity {
        class Course
        class Review
        class SavedCourseList
    }
    Main --> AppBuilder
    CompareCoursesMain --> AppBuilder
    AppBuilder --> ViewManager
    ViewManager --> ViewManagerModel
    ViewManager o-- CourseBrowser
    ViewManager o-- CompareCoursesView
    ViewManager o-- SubmitReviewView
    ViewManager o-- SavedCoursesView
    CourseBrowser --> SavedCoursesView : selected code callback
    SavedCoursesView --> SavedCoursesController
    SavedCoursesView --> SavedCoursesViewModel
    SavedCoursesController --> SavedCoursesInputBoundary
    SavedCoursesInteractor ..|> SavedCoursesInputBoundary
    SavedCoursesInteractor --> SavedCourseRepository
    SavedCoursesInteractor --> CourseCatalog
    SavedCoursesInteractor --> SavedCourseList
    SavedCoursesInteractor --> SavedCoursesOutputBoundary
    SavedCoursesPresenter ..|> SavedCoursesOutputBoundary
    SavedCoursesPresenter --> SavedCoursesViewModel
    JsonSavedCourseRepository ..|> SavedCourseRepository
    SavedCourseRepository --> SavedCourseList
    SubmitReviewView --> SubmitReviewController
    SubmitReviewView --> SubmitReviewViewModel
    SubmitReviewController --> SubmitReviewInputBoundary
    SubmitReviewInteractor ..|> SubmitReviewInputBoundary
    SubmitReviewInteractor --> CourseCatalog
    SubmitReviewInteractor --> ReviewSubmissionRepository
    SubmitReviewInteractor --> SubmitReviewOutputBoundary
    SubmitReviewPresenter ..|> SubmitReviewOutputBoundary
    SubmitReviewPresenter --> SubmitReviewViewModel
    CourseBrowser --> SearchController
    CourseBrowser --> SearchViewModel
    SearchController --> SearchInputBoundary
    SearchCourses ..|> SearchInputBoundary
    SearchCourses --> SearchOutputBoundary
    SearchPresenter ..|> SearchOutputBoundary
    SearchPresenter --> SearchViewModel
    SearchCourses --> CourseSearchCatalog
    CompareCoursesView --> CompareCoursesController
    ComparisonConsole --> CompareCoursesController
    CompareCoursesView --> CompareCoursesViewModel
    ComparisonConsole --> CompareCoursesViewModel
    CompareCoursesController --> CompareCourses
    CompareCoursesInteractor ..|> CompareCourses
    CompareCoursesInteractor --> CompareCoursesOutputBoundary
    CompareCoursesPresenter ..|> CompareCoursesOutputBoundary
    CompareCoursesPresenter --> CompareCoursesViewModel
    CompareCoursesInteractor --> CourseCatalog
    CompareCoursesInteractor --> ReviewRepository
    HttpCourseCatalog ..|> CourseCatalog
    HttpCourseCatalog ..|> CourseSearchCatalog
    TsvCourseCatalogue ..|> CourseCatalog
    TsvCourseCatalogue ..|> CourseSearchCatalog
    DemoReviewRepository ..|> ReviewRepository
    JsonReviewRepository ..|> ReviewRepository
    JsonReviewRepository ..|> ReviewSubmissionRepository
    CourseCatalog --> Course
    ReviewRepository --> Review
```

The diagram shows all four wired Swing features and the console. Carey's original `SubmitReviewExample` remains a standalone prototype.

## Dependency Rule and data ownership

An interactor can call a presenter or fetch data without importing Swing, Gson or a concrete repository. It declares the interface it needs in the use-case layer. The outer implementation implements that interface, and the app supplies the concrete object through the constructor. For example, `CompareCoursesInteractor` imports `CourseCatalog`, while only the app chooses between HTTP and TSV. The same interactor accepts a lambda in a test. [CSC207 Clean Architecture chapter](https://github.com/CSC207-UofT/207-course-notes/blob/main/11-clean-architecture.md)

| Data and owner | Contract | Meaning for callers |
|---|---|---|
| Official course metadata, shared | `CourseCatalog.findByCode(normalizedCode)` | One `Course`, an empty `Optional` for an unknown code, or `DataAccessException` for a failed read. Preserve missing credits and calendar links. |
| Official catalog search, shared with UC1 | `CourseSearchCatalog.search(query, page, pageSize)` | Returns a `CourseSearchPage` with course entities, total and pagination. `HttpCourseCatalog` is the only client for the standalone UofT API. |
| User ratings, Carey / Jimmy | `ReviewRepository.findByCourseCode(normalizedCode)` | A successful empty list means zero reviews. A failed read means the count and averages are unknown. Each `Review` carries enjoyment, difficulty and workload ratings from 1–5. |
| Review submissions, Carey | `ReviewSubmissionRepository.save(submission)` | Saves course, term, ratings, and comment. A normal return confirms that the local file was replaced successfully. |
| Saved references, Lucas's branch | `SavedCourseRepository.load/addIfAbsent/removeIfPresent` | Membership belongs to a profile and uses course codes. The interactor checks the official catalog when required. The repository stores profile membership independently. |

## AppBuilder and navigation

1. `Main` starts Swing on the event-dispatch thread. `AppBuilder.configured()` chooses one catalog object and passes it as both the search and exact-lookup interfaces. A `catalogue.path` takes priority, followed by `catalogue.mode=demo`, followed by HTTP. The existing `catalogue.api` override selects the HTTP base URL. Review data has its own repository and visible source label.
2. `build()` creates a view model and presenter for each feature, injects gateways and presenter into the interactor, then gives the view its controller and model. `comparisonController(...)` also serves the console's `createConsole(...)` factory. The standalone console retains its original live-catalog/demo-review configuration.
3. `ViewManager.addView(screen, panel)` registers one card and navigation button. Search opens first. A button changes `ViewManagerModel`, whose property-change listener selects the matching card. Switching cards preserves the inputs and selection. After a review is saved, opening the comparison card refreshes its last requested pair.
4. The search browser subscribes when attached and renders the latest immutable presenter state on the event-dispatch thread. UC3's model emits an event for each immutable state. Its Swing view subscribes when attached, posts rendering to the event-dispatch thread, and unsubscribes when removed. Both views use background workers for catalog requests.

The canonical example also centralizes wiring, shares one data-access implementation across use cases, and lets the view manager listen for navigation changes. This project uses the JDK listener support already present in UC3. [ca-login AppBuilder](https://github.com/CSC207-2026F-UofT/ca-login/blob/main/src/main/java/app/AppBuilder.java) · [Main](https://github.com/CSC207-2026F-UofT/ca-login/blob/main/src/main/java/app/Main.java) · [ViewManager](https://github.com/CSC207-2026F-UofT/ca-login/blob/main/src/main/java/view/ViewManager.java)

## UC3 as a working reference

```mermaid
sequenceDiagram
    actor Student
    participant View as Swing panel or console
    participant C as CompareCoursesController
    participant I as CompareCoursesInteractor
    participant Catalog as CourseCatalog
    participant Repo as ReviewRepository
    participant P as CompareCoursesPresenter
    participant VM as CompareCoursesViewModel
    Student->>View: Enter two course codes
    View->>C: compare(first, second)
    C->>I: CompareCourses.compare(ComparisonInput)
    alt Inputs valid and both courses found
        I->>Catalog: findByCode for each normalized code
        I->>Repo: findByCourseCode for each course
        I->>P: presentComparison(ComparisonOutput)
    else Validation or catalog lookup fails
        I->>P: presentFailure(ComparisonException)
    end
    P->>VM: Replace State
    VM-->>View: Notify listener
    View-->>Student: Two ordered columns or an error
```

`CompareCourses` is the input boundary, `ComparisonInput` is the request, and `CompareCoursesOutputBoundary` is the interactor's only presentation dependency. Each output column contains official metadata plus an optional `ReviewSummary`. A failed review read makes just that column's review statistics unavailable. The presenter formats missing fields, counts and averages before publishing view state. The Swing panel and console only lay out those display values. [Course login interactor](https://github.com/CSC207-2026F-UofT/ca-login/blob/main/src/main/java/use_case/login/LoginInteractor.java) · [Course login presenter](https://github.com/CSC207-2026F-UofT/ca-login/blob/main/src/main/java/interface_adapter/login/LoginPresenter.java)

## File ownership and next steps

| Owner | Files and responsibility | Next integration step |
|---|---|---|
| **Savir · UC1** | `usecase/search`, `interfaceadapter/search`, `view/CourseBrowser.java` and search tests | Search, filtering, paging, retry and inspection run in the first card. If the group wants actions on a selected row, pass its course code to the destination feature's controller and coordinate navigation through the shared model. |
| **Carey · UC2** | `usecase/submitreview`, `interfaceadapter/submitreview`, `view/SubmitReviewView.java` and submission tests | Shared demo profile identity, review author storage and per-profile uniqueness are integrated. |
| **Jimmy · UC3** | `usecase/compare`, `interfaceadapter/compare`, `view/CompareCoursesView.java`, `console`, comparison tests | The Swing workflow tests exercise refreshed counts, averages, and failure states after a submission. |
| **Lucas · UC4** | `entity/SavedCourseList`, `usecase/savedcourses`, `interfaceadapter/savedcourses`, `view/SavedCoursesView`, repositories and tests | Integrated with the shared shell and UC1 selected-code action. Coordinate future shared identity with UC2. |
| **Shared · coordinate with affected owners** | `app`, `ViewManagerModel`, `view/ViewManager`, `entity`, `usecase/gateway`, `dataaccess` and the architecture guide | Add one `Screen` value and one `views.addView(...)` call per finished screen. Give each engine only the gateway operations that it consumes. |

**Decisions for the group.** Confirm UC1's Save button and provisional demo-profile name against the original blueprint.
UC4's JSON location is configurable and defaults to `saved-courses.json`. The profile registry reads UC4 owner names through its gateway.

## Verification

| Snapshot | Maven result | Checkstyle |
|---|---:|---:|
| Shared base `a5a6b62` before edits | 100 tests passed | 0 violations |
| Foundation on shared base | 103 tests passed | 0 violations |
| Temporary export of UC4 `3edab4f` with foundation Java changes | 199 tests passed, including 96 UC4 cases | 0 violations |
| Persistent reviews on merged UC2 `374acd1` | 239 tests passed | 0 violations |
| UC4 GUI on merged PR #10 `7a9da83` | 254 tests passed | 0 violations |

On December 5, 2026, the repository user manually completed all eight UC4 walkthrough steps and reported no unexpected
errors across all four use cases, restarts, profile separation, an API outage, and storage-error recovery.
This desktop verification was performed by the user; Codex's desktop-control tools remained unavailable.
See [the recorded results and reproduction steps](UC4_VERIFICATION.md).

The first three builds compiled and packaged under Java 11, with zero failed, errored or skipped tests. Their final suites ran headless with Maven offline. HTTP adapter tests exercise both endpoints with loopback servers. The temporary UC4 build checked source and test compatibility without changing branch history. In separate launch checks, the original console accepted `q` and the actual Swing window displayed all eight offline demo courses.

The persistent review suite uses temporary files. Its Swing tests cover automatic refresh, overlapping submission and comparison, restart, and failure recovery. A separate Java 11 smoke test launched `Main` in two successive JVMs with an isolated review file and the offline catalog. A CSC207H1 review submitted in the first window appeared on return to the comparison and after relaunch with the same three averages. MAT137Y1 remained at zero reviews.

Three new tests cover navigation notifications, exact lookup in an offline catalog, and an assembled Swing workflow. The workflow searches the bundled fixture, compares two records with injected reviews, navigates back to the original selection, and clears both result columns after invalid input. Run `mvn clean verify` to reproduce the foundation checks. The project uses the course's headless acceptance-testing approach for an existing Swing application. [SweetHomeMockInternship](https://github.com/CSC207-2026F-UofT/SweetHomeMockInternship) · [CSC207 course notes](https://github.com/CSC207-UofT/207-course-notes)

## Files in the foundation change

Java paths in this inventory are relative to the indicated `ratemycourse` package root.

| Root | Created | Modified |
|---|---|---|
| Repository | `docs/ARCHITECTURE.md` | `README.md` |
| `src/main/java/ratemycourse` | `app/AppBuilder.java`, `interfaceadapter/ViewManagerModel.java`, `view/ViewManager.java`, `view/CompareCoursesView.java` | `app/Main.java`, `app/CompareCoursesMain.java`, `dataaccess/TsvCourseCatalogue.java`, `interfaceadapter/search/SearchPresenter.java`, `view/CourseBrowser.java` |
| `src/test/java/ratemycourse` | `app/AppBuilderTest.java`, `interfaceadapter/ViewManagerModelTest.java` | `dataaccess/TsvCourseCatalogueTest.java` |
