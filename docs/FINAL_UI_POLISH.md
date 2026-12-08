# Responsive layout and search verification

## Inspector actions

Select a course in **Find courses** or **Saved courses** and drag the divider toward the inspector. At normal widths, the three actions share one row. When the widest label would no longer fit in each button, the same buttons stack in keyboard traversal order. The inspector body scrolls independently of the buttons.

![Saved courses at 1024 × 768 with the divider at its right limit and all three action labels visible](images/final-ui-polish/responsive-actions.png)

## Department and title searches

The application recognizes a department from course codes in the catalogue results. Optional subject and level filters still apply. Searching for `MAT` with subject `CSC` returned zero matches. With subject `MAT` and level 2, it returned Mathematics courses at the 200 level. Use `title:mat` to look for the letters in a title.

| Search | Live and offline matches | Pages of up to 20 |
|---|---:|---:|
| `MAT` or `mat` | 103 | 6 |
| `CSC` | 85 | 5 |
| `MAT2` | 26 | 2 |
| `CSC207` | 1 | 1 |
| `calculus` | 20 | 1 |
| `software design` | 3 | 1 |
| `title:mat` | 242 | 13 |

The walkthrough checked every page of each query against its displayed total. Both catalogue modes use the same matching rules. The live adapter requests pages for the narrowed text query. Paging through filtered results reuses the matches already fetched. Submitting a new search refreshes the results.

![Page two of MAT results with 103 courses in total](images/final-ui-polish/department-search.png)

## Review spacing

The student-review count and rating values share a right edge with a 12-pixel gutter inside the scrollable inspector. The comparison cards use the same rating scale and retain their 16-pixel card padding.

![Review count, three aligned values, a written comment and review navigation beside the scrollbar](images/final-ui-polish/review-spacing.png)

## Autocomplete dismissal

On the original desktop build, hovering over a highlighted suggestion started Swing's row tooltip. Pressing Enter filled the field and closed the suggestion list, but the separate `JToolTip` containing the course code and title stayed visible. The picker now excludes its suggestion list from tooltip handling. The course results and saved-course lists retain their row tooltips.

![Highlighted CSC207H1 suggestion before Enter](images/final-ui-polish/highlighted-suggestion.png)

![CSC207H1 accepted in the focused comparison field with the popup and tooltip dismissed](images/final-ui-polish/accepted-suggestion.png)

## Verification

- Resized the running Swing application to 1024 × 768, 1280 × 720, 1440 × 900 and 1920 × 1080. Dragged both split panes to both limits at each size and checked button bounds, focusability, rating widths and scrollbar clearance. The 1920 × 1080 test used 100% Java UI scaling.
- Exercised Find courses, Saved courses, Compare courses and Submit review on a disposable full demonstration dataset. Saved CSC207H1, compared it with PSY100H1, submitted a review and reopened its comment. A new JVM restored the active profile and its saved course.
- Tested keyboard and mouse selection, arrow navigation, Escape, focus loss, tab changes and action-triggered dismissal. Regression tests cover a late catalogue response after Escape and ambiguous course codes.
- Ran `python scripts/demo.py launch` and `python scripts/demo.py launch --offline` from an isolated checkout. Both opened the full 6,497-course catalogue and restored the test profile.
- Java 11 Maven `clean verify` passed 297 tests with zero failures, errors, skips or Checkstyle violations. All 12 Python generator tests passed.
