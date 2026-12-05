package ratemycourse.interfaceadapter.savedcourses;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import ratemycourse.usecase.savedcourses.LoadSavedCoursesInputData;
import ratemycourse.usecase.savedcourses.LoadSavedCoursesOutputData;
import ratemycourse.usecase.savedcourses.RemoveCourseInputData;
import ratemycourse.usecase.savedcourses.RemoveCourseOutputData;
import ratemycourse.usecase.savedcourses.SaveCourseInputData;
import ratemycourse.usecase.savedcourses.SaveCourseOutputData;
import ratemycourse.usecase.savedcourses.SavedCourseItemData;
import ratemycourse.usecase.savedcourses.SavedCourseItemData.MetadataStatus;
import ratemycourse.usecase.savedcourses.SavedCoursesFailure;
import ratemycourse.usecase.savedcourses.SavedCoursesInputBoundary;

import static org.junit.jupiter.api.Assertions.*;

class SavedCoursesPresentationTest {
    @Test
    void controllerPackagesRawRequestsWithOneFixedProfileAndDelegatesUnexpectedFailure() {
        List<String> received = new ArrayList<>();
        SavedCoursesInputBoundary input = new SavedCoursesInputBoundary() {
            public void save(SaveCourseInputData data) {
                received.add(data.getProfileId());
                received.add(data.getCourseCode());
            }

            public void load(LoadSavedCoursesInputData data) {
                received.add(data.getProfileId());
            }

            public void remove(RemoveCourseInputData data) {
                received.add(data.getProfileId());
                received.add(data.getCourseCode());
            }
        };
        AtomicInteger unexpected = new AtomicInteger();
        SavedCoursesController controller = new SavedCoursesController(input, " Alice ", unexpected::incrementAndGet);
        controller.save(" csc207h1 ");
        controller.load();
        controller.remove(" csc108h1 ");
        controller.reportUnexpectedFailure();
        assertEquals(List.of(" Alice ", " csc207h1 ", " Alice ", " Alice ", " csc108h1 "), received);
        assertEquals(1, unexpected.get());
    }

    @Test
    void formatsImmutableOrderedMetadataAndPublishesEveryReplacementUntilListenerIsRemoved() {
        SavedCoursesViewModel model = new SavedCoursesViewModel();
        SavedCoursesPresenter presenter = new SavedCoursesPresenter(model);
        AtomicInteger changes = new AtomicInteger();
        java.beans.PropertyChangeListener listener = event -> {
            assertSame(model.getState(), event.getNewValue());
            changes.incrementAndGet();
        };
        model.addListener(listener);
        presenter.presentLoad(new LoadSavedCoursesOutputData("Alice", List.of(
                new SavedCourseItemData("CSC207H1", Optional.of("Software Design"), MetadataStatus.AVAILABLE,
                        "Arts & Science", Optional.of(new BigDecimal("0.5")), List.of("https://example.com/CSC207H1")),
                new SavedCourseItemData("CSC108H1", Optional.empty(), MetadataStatus.NOT_FOUND),
                new SavedCourseItemData("MAT137Y1", Optional.empty(), MetadataStatus.UNAVAILABLE))));
        SavedCoursesViewModel.State snapshot = model.getState();
        assertEquals("CSC207H1", snapshot.courses.get(0).code);
        assertTrue(snapshot.courses.get(0).details.contains("Credits: 0.5"));
        assertTrue(snapshot.courses.get(0).details.contains("Arts & Science"));
        assertTrue(snapshot.courses.get(0).details.contains("https://example.com/CSC207H1"));
        assertTrue(snapshot.courses.get(1).label.contains("No longer listed"));
        assertTrue(snapshot.courses.get(2).label.contains("unavailable"));
        assertThrows(UnsupportedOperationException.class, () -> snapshot.courses.clear());
        presenter.presentRemove(new RemoveCourseOutputData("Alice", "CSC207H1", true));
        assertEquals(3, snapshot.courses.size());
        assertEquals(2, model.getState().courses.size());
        assertEquals(2, changes.get());
        model.removeListener(listener);
        presenter.presentLoad(new LoadSavedCoursesOutputData("Alice", List.of()));
        assertEquals(2, changes.get());
        assertTrue(model.getState().message.contains("No saved courses"));
    }

    @ParameterizedTest
    @EnumSource(SavedCoursesFailure.Reason.class)
    void failuresKeepReferencesAndSuccessClearsErrors(SavedCoursesFailure.Reason reason) {
        SavedCoursesViewModel model = new SavedCoursesViewModel();
        SavedCoursesPresenter presenter = new SavedCoursesPresenter(model);
        presenter.presentSave(new SaveCourseOutputData("Alice", "CSC207H1", true));
        presenter.presentFailure(new SavedCoursesFailure(SavedCoursesFailure.Operation.SAVE, reason, "Alice", "MAT137Y1"));
        assertFalse(model.getState().error.isBlank());
        assertEquals(1, model.getState().courses.size());
        presenter.presentSave(new SaveCourseOutputData("Alice", "CSC207H1", false));
        assertEquals(1, model.getState().courses.size());
        assertTrue(model.getState().error.isEmpty());
        assertTrue(model.getState().message.contains("already saved"));
    }
}
