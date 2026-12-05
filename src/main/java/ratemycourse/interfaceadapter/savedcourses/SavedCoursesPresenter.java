package ratemycourse.interfaceadapter.savedcourses;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import ratemycourse.interfaceadapter.savedcourses.SavedCoursesViewModel.Row;
import ratemycourse.interfaceadapter.savedcourses.SavedCoursesViewModel.State;
import ratemycourse.usecase.savedcourses.LoadSavedCoursesOutputData;
import ratemycourse.usecase.savedcourses.RemoveCourseOutputData;
import ratemycourse.usecase.savedcourses.SaveCourseOutputData;
import ratemycourse.usecase.savedcourses.SavedCourseItemData;
import ratemycourse.usecase.savedcourses.SavedCoursesFailure;
import ratemycourse.usecase.savedcourses.SavedCoursesOutputBoundary;

/** Formats confirmed outcomes without accessing repositories, Swing, or the network. */
public final class SavedCoursesPresenter implements SavedCoursesOutputBoundary {
    private final SavedCoursesViewModel model;

    public SavedCoursesPresenter(SavedCoursesViewModel model) {
        this.model = model;
    }

    @Override
    public void presentSave(SaveCourseOutputData output) {
        List<Row> rows = new ArrayList<>(model.getState().courses);
        if (rows.stream().noneMatch(row -> row.code.equals(output.courseCode))) {
            rows.add(new Row(output.courseCode, output.courseCode,
                    output.courseCode + "\nMetadata has not been loaded. Select Refresh to retry."));
        }
        String notice = output.added ? "Saved " + output.courseCode + "." : output.courseCode + " is already saved.";
        model.show(new State(rows, notice, "", notice));
    }

    @Override
    public void presentLoad(LoadSavedCoursesOutputData output) {
        List<Row> rows = output.items.stream().map(SavedCoursesPresenter::row).collect(Collectors.toList());
        String summary = rows.isEmpty() ? "No saved courses. Save a course from Find courses or enter its code above."
                : rows.size() + (rows.size() == 1 ? " saved course." : " saved courses.");
        String notice = model.getState().notice;
        model.show(new State(rows, notice.isEmpty() ? summary : notice + " " + summary, "", notice));
    }

    @Override
    public void presentRemove(RemoveCourseOutputData output) {
        List<Row> rows = model.getState().courses.stream().filter(row -> !row.code.equals(output.courseCode))
                .collect(Collectors.toList());
        String notice = output.removed ? "Removed " + output.courseCode + "." : output.courseCode + " was already absent.";
        String message = rows.isEmpty() ? notice + " No saved courses." : notice;
        model.show(new State(rows, message, "", notice));
    }

    @Override
    public void presentFailure(SavedCoursesFailure failure) {
        String message;
        switch (failure.reason) {
            case INVALID_INPUT:
                message = "Use a nonblank demo profile and a full course code (for example, CSC207H1).";
                break;
            case UNKNOWN_COURSE:
                message = failure.courseCode + " was not found in the course catalog.";
                break;
            case CATALOG_FAILURE:
                message = "Could not verify the course because the catalog is unavailable. Please retry.";
                break;
            case STORAGE_FAILURE:
                message = "Could not " + failure.operation.name().toLowerCase(java.util.Locale.ROOT)
                        + " saved courses. Check the storage file and its directory, then retry.";
                break;
            default:
                throw new IllegalStateException("Unknown saved-course failure: " + failure.reason);
        }
        showError(message);
    }

    public void unexpectedFailure() {
        showError("The saved-course operation could not finish. Select Refresh to check storage before retrying.");
    }

    private void showError(String message) {
        model.show(new State(model.getState().courses, message, message, ""));
    }

    private static Row row(SavedCourseItemData item) {
        String metadata;
        switch (item.metadataStatus) {
            case AVAILABLE:
                metadata = item.title.orElseThrow();
                break;
            case NOT_FOUND:
                metadata = "No longer listed in the catalog";
                break;
            case UNAVAILABLE:
                metadata = "Course information unavailable";
                break;
            default:
                throw new IllegalStateException("Unknown metadata status");
        }
        String label = item.courseCode + " — " + metadata;
        String details = label + "\n\nFaculty: " + (item.faculty.isBlank() ? "Not provided" : item.faculty)
                + "\nCredits: " + item.credits.map(BigDecimal::toPlainString).orElse("Not provided")
                + "\n\nOfficial listings:\n" + (item.calendarLinks.isEmpty() ? "Not provided"
                : String.join("\n", item.calendarLinks));
        if (item.metadataStatus != SavedCourseItemData.MetadataStatus.AVAILABLE) {
            details += "\n\nYour saved reference is retained. You can remove it or refresh its information later.";
        }
        return new Row(item.courseCode, label, details);
    }
}
