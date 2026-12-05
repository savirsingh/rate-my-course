# Rate My Course

Open the shared Swing application to find UofT courses, submit reviews, compare course ratings, and manage saved courses.
With JDK 11 and Maven 3.9, run the following from the repository root.

```sh
mvn -q compile exec:java "-Dexec.mainClass=ratemycourse.app.Main"
```

Add `"-Dcatalogue.mode=demo"` to use the eight-course offline catalog. The Swing application saves submitted reviews to `reviews.json` in its working directory. Set `"-Dreviews.path=path/to/reviews.json"` to use another file.

### Saved courses (UC4)

Select a result in **Find courses**, inspect its information, and click **Save selected course**. The application opens
**Saved courses** and confirms the save. You can also enter a full course code there and click **Save course**.
Select a saved row to inspect its title, faculty, available credits, and official links. **Refresh** reloads the list and
current metadata; **Remove selected course** removes the selected reference without looking up the course again.

Saved references persist in `saved-courses.json` in saved order. Duplicates are successful no-ops. A missing course or a
catalog outage leaves its reference visible and removable. Storage failures show an error and keep the last displayed list;
that list is a previous snapshot until Refresh succeeds. Runtime data is ignored by Git.

Use `"-Dsavedcourses.path=path/to/saved.json"` to select another file; its parent directory must already exist.
UC4 uses the provisional demo profile `demo-profile`, configurable with `"-Dprofile.id=Alice"`. IDs are case-sensitive,
with surrounding whitespace removed. Reusing a file with another ID loads that profile's separate list.
The shared selector described in the architecture notes has not been implemented. This option applies to UC4 only;
UC2 reviews remain unattributed. The original blueprint is not in this checkout, so the default name and UC1 button
placement must be confirmed against that document. A shared identity system requires coordination with UC2.

![Saved courses with current course information](docs/images/uc4-saved-courses.png)

See the [UC4 walkthrough, capture method, and completed manual verification](docs/UC4_VERIFICATION.md).

To try persistence with a separate file, run this command twice from the same directory.

```sh
mvn -q compile exec:java "-Dexec.mainClass=ratemycourse.app.Main" "-Dcatalogue.mode=demo" "-Dreviews.path=target/manual-check/reviews.json"
```

1. On the first run, compare **CSC207H1** with **MAT137Y1**. A fresh file gives both courses zero reviews.
2. Open **Submit review** and enter **CSC207H1**, a term, and ratings of **5**, **2**, and **1**. Submit and wait for confirmation.
3. Return to **Compare courses**. CSC207H1 now shows one review and averages of **5.00**, **2.00**, and **1.00**. MAT137Y1 still has zero reviews.
4. Close the window and run the same command again. Compare the same two courses and check that the results match. Maven clears this walkthrough's `target` directory when you run `clean`.

The team guide includes the initial audit, diagrams, shared contracts, and integration steps for all four owners. [Architecture guide](docs/ARCHITECTURE.md)

## UC3 · Compare two courses

Rate My Course compares two UofT courses in the terminal. Course titles, primary faculty, available credits and official calendar links come from the deployed 2026–2027 catalog. The console labels student ratings as **DEMO** because they come from fictional, in-memory reviews. [Course catalog API](https://unofficial-uoft-course-api-26-27.onrender.com/docs)

### Run the terminal demo

From the repository root, use JDK 11 and Maven 3.9 to build, test and launch the console.

```sh
mvn clean verify
mvn -q compile exec:java
```

Enter `CSC207H1` and `MAT237Y1` to compare two courses with demo reviews. Type `y`, then enter `APS111H1` and `CSC207H1` to see an Engineering course with published credits and no demo reviews. Type `n` after a comparison or `q` at a course prompt to exit.

The demo needs an internet connection. The first lookup can take a minute while the catalog wakes up. Each course's calendar references appear below the table so the full URLs can be opened or copied. The tests use local fixtures and can run offline once Maven has downloaded the dependencies.

| Display | Meaning |
|---|---|
| Not provided | The catalog omitted this metadata. |
| 0 reviews, N/A averages | The review lookup succeeded and returned no reviews for this course. |
| Unavailable | The review lookup failed for this course. Its count and averages are unknown. |

### How UC3's Clean Architecture engine works

1. `ComparisonConsole` reads two codes. `CompareCoursesController` puts them in a `ComparisonInput` and calls `CompareCourses`, the input boundary.
2. `CompareCoursesInteractor` validates the pair, asks `CourseCatalog` and `ReviewRepository` for data, and calculates a `ReviewSummary` for each successful review lookup.
3. The interactor calls `CompareCoursesOutputBoundary` once with either a `ComparisonOutput` or a typed `ComparisonException`. A review read failure affects only its own course column.
4. `CompareCoursesPresenter` converts that outcome into display values. It replaces the state in `CompareCoursesViewModel`, clearing the previous comparison on failure and the previous error on success.
5. The view model notifies the subscribed console. The console reads its state and `ComparisonTable` lays out the columns and full calendar links.

`AppBuilder` assembles the comparison engine for the Swing application and the `CompareCoursesMain` console launcher. Entities and use-case classes depend only on the JDK and other inner-layer types. The HTTP adapter and presenter implement interfaces owned by the use-case layer. [CSC207 Chapter 11](https://github.com/CSC207-UofT/207-course-notes/blob/main/11-clean-architecture.md)

### Team integration

- **Savir (UC1) and Lucas (UC4)** can reuse `ratemycourse.entity.Course`, `Review` and the read interfaces in `ratemycourse.usecase.gateway` when their own interactors need course or review data. The catalog returns an empty `Optional` for an unknown code and raises `DataAccessException` on a failed lookup.
- **Carey (UC2)** owns review submission. The Swing application's `JsonReviewRepository` implements the submission and comparison gateways. UC2 confirms each save and UC3 calculates counts and averages from the stored ratings.
- **Jimmy (UC3)** maintains the Swing and console comparison views. Both call the same comparison engine and subscribe to its view model.

## Team project notes

Please keep this up-to-date with information about your project throughout the term.

The readme should include information such as:
- a summary of what your application is all about
- a list of the user stories, along with who is responsible for each one
- information about the API(s) that your project uses 
- screenshots or animations demonstrating current functionality

By keeping this README up-to-date,
your team will find it easier to prepare for the final presentation
at the end of the term.
