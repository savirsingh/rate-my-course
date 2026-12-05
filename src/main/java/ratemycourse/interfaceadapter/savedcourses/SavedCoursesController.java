package ratemycourse.interfaceadapter.savedcourses;

import java.util.Objects;
import ratemycourse.usecase.savedcourses.LoadSavedCoursesInputData;
import ratemycourse.usecase.savedcourses.RemoveCourseInputData;
import ratemycourse.usecase.savedcourses.SaveCourseInputData;
import ratemycourse.usecase.savedcourses.SavedCoursesInputBoundary;

/** Packages UI requests; validation and membership rules remain in the interactor. */
public final class SavedCoursesController {
    private final SavedCoursesInputBoundary input;
    private final String profileId;
    private final Runnable unexpectedFailure;

    public SavedCoursesController(SavedCoursesInputBoundary input, String profileId, Runnable unexpectedFailure) {
        this.input = Objects.requireNonNull(input);
        this.profileId = profileId;
        this.unexpectedFailure = Objects.requireNonNull(unexpectedFailure);
    }

    public void save(String code) {
        input.save(new SaveCourseInputData(profileId, code));
    }

    public void load() {
        input.load(new LoadSavedCoursesInputData(profileId));
    }

    public void remove(String code) {
        input.remove(new RemoveCourseInputData(profileId, code));
    }

    public void reportUnexpectedFailure() {
        unexpectedFailure.run();
    }
}
