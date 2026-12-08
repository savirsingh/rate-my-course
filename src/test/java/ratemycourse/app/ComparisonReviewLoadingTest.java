package ratemycourse.app;

import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import javax.swing.JTextArea;
import org.junit.jupiter.api.Test;
import ratemycourse.dataaccess.TsvCourseCatalogue;
import ratemycourse.entity.Review;
import ratemycourse.entity.ReviewDetails;
import ratemycourse.interfaceadapter.compare.CompareCoursesViewModel;
import ratemycourse.interfaceadapter.inspectreviews.ReviewsController;
import ratemycourse.interfaceadapter.inspectreviews.ReviewsViewModel;
import ratemycourse.usecase.gateway.DataAccessException;
import ratemycourse.usecase.inspectreviews.InspectReviewsInteractor;
import ratemycourse.usecase.search.CourseSelection;
import ratemycourse.view.CompareCoursesView;
import ratemycourse.view.ReviewInspector;

import static org.junit.jupiter.api.Assertions.*;
import static ratemycourse.app.CourseFlowDriver.button;
import static ratemycourse.app.CourseFlowDriver.children;
import static ratemycourse.app.CourseFlowDriver.edt;
import static ratemycourse.app.CourseFlowDriver.field;
import static ratemycourse.app.CourseFlowDriver.label;
import static ratemycourse.app.CourseFlowDriver.review;

class ComparisonReviewLoadingTest {
    private final BlockingQueue<Runnable> leftReads = new LinkedBlockingQueue<>();
    private final BlockingQueue<Runnable> rightReads = new LinkedBlockingQueue<>();
    private final InspectReviewsInteractor inspect = new InspectReviewsInteractor(code -> {
        switch (code) {
            case "CSC207H1":
                return List.of(new ReviewDetails(new Review(2, 3, 4), "spring", "Old comparison", "Ada"));
            case "MAT137Y1":
                throw new DataAccessException("Cannot read these reviews.");
            case "CSC148H1":
                return List.of();
            default:
                throw new AssertionError("Unexpected review lookup for " + code);
        }
    });

    @Test
    void lateSuccessAndFailureCannotReplaceTheNewPairsEmptyAndUnavailableStates() throws Exception {
        TsvCourseCatalogue catalog = TsvCourseCatalogue.bundledDemo();
        CompareCoursesView compare = edt(() -> {
            CompareCoursesViewModel model = new CompareCoursesViewModel("Test reviews");
            return new CompareCoursesView(AppBuilder.comparisonController(catalog, code -> List.of(), model), model,
                    "Test catalogue", new CourseSelection(catalog), inspector(leftReads), inspector(rightReads));
        });
        compare(compare, "csc207", "mat137");
        Runnable oldLeft = next(leftReads);
        Runnable oldRight = next(rightReads);
        compare(compare, "mat137", "csc148");
        Runnable newLeft = next(leftReads);
        Runnable newRight = next(rightReads);
        assertTrue(edt(() -> children(compare, ReviewInspector.class).stream().allMatch(side -> label(side, "Loading reviews…"))));
        newRight.run();
        newLeft.run();
        oldLeft.run();
        oldRight.run();
        edt(() -> {
            List<ReviewInspector> sides = children(compare, ReviewInspector.class);
            String message = children(sides.get(0), JTextArea.class).get(0).getText();
            assertTrue(message.contains("Review storage unavailable."));
            assertTrue(button(sides.get(0), "Retry reviews").isEnabled());
            assertTrue(label(sides.get(1), "No reviews yet."));
            assertTrue(review(compare).isEmpty());
            return null;
        });
    }

    private ReviewInspector inspector(BlockingQueue<Runnable> reads) {
        ReviewsViewModel model = new ReviewsViewModel();
        return new ReviewInspector(new ReviewsController(inspect, model, reads::add), model, ReviewInspector.Mode.LIST_ONLY);
    }

    private static Runnable next(BlockingQueue<Runnable> reads) throws InterruptedException {
        Runnable read = reads.poll(5, TimeUnit.SECONDS);
        assertNotNull(read, "Expected the comparison to request this column's reviews");
        return read;
    }

    private static void compare(CompareCoursesView view, String left, String right) throws Exception {
        edt(() -> {
            field(view, 0).setText(left);
            field(view, 1).setText(right);
            button(view, "Compare").doClick(0);
            return null;
        });
    }
}
