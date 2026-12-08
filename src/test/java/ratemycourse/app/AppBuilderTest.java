package ratemycourse.app;

import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;
import javax.swing.AbstractButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JTextPane;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import ratemycourse.dataaccess.TsvCourseCatalogue;
import ratemycourse.dataaccess.InMemoryReviewRepository;
import ratemycourse.entity.Review;
import ratemycourse.usecase.gateway.DataAccessException;
import ratemycourse.usecase.gateway.ReviewRepository;
import ratemycourse.view.CompareCoursesView;
import ratemycourse.view.CourseBrowser;
import ratemycourse.view.ReviewFormDriver;
import ratemycourse.view.ViewManager;
import ratemycourse.view.SubmitReviewView;

import static org.junit.jupiter.api.Assertions.*;

class AppBuilderTest {
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void configuredShellSeparatesNormalAndSyntheticProfilesAndLabels(boolean synthetic, @TempDir Path directory) throws Exception {
        String previousReviews = System.setProperty("reviews.path", directory.resolve("reviews.json").toString());
        String previousSaved = System.setProperty("savedcourses.path", directory.resolve("profiles.json").toString());
        String previousFlag = System.setProperty("reviews.synthetic", Boolean.toString(synthetic));
        String previousMode = System.setProperty("catalogue.mode", "demo");
        try {
            ViewManager shell = open(AppBuilder.configured());
            try {
                selectProfile(shell, "Lucas");
                assertFalse(Files.exists(directory.resolve("profiles.json")), "The configured saved-course file belongs to UC4");
                onEdt(() -> {
                    String demo = "Synthetic demonstration reviews";
                    String source = synthetic ? demo : "Locally saved reviews";
                    assertEquals(synthetic, children(shell, JLabel.class).stream()
                            .anyMatch(label -> demo.equals(label.getText())));
                    CompareCoursesView compare = children(shell, CompareCoursesView.class).get(0);
                    assertTrue(children(compare, JLabel.class).stream()
                            .anyMatch(label -> ("Review source: " + source).equals(label.getText())));
                    return null;
                });
            } finally {
                close(shell);
            }
            System.setProperty("reviews.synthetic", Boolean.toString(!synthetic));
            ViewManager other = open(AppBuilder.configured());
            try {
                onEdt(() -> {
                    JComboBox<?> dropdown = children(other, JComboBox.class).get(0);
                    assertEquals(1, dropdown.getItemCount());
                    assertEquals("demo-profile", dropdown.getSelectedItem());
                    return null;
                });
            } finally {
                close(other);
            }
        } finally {
            restoreProperty("reviews.path", previousReviews);
            restoreProperty("savedcourses.path", previousSaved);
            restoreProperty("reviews.synthetic", previousFlag);
            restoreProperty("catalogue.mode", previousMode);
        }
    }

    @Test
    void ratingsAlignAcrossWindowSizesWhenOnlyOneCourseHasReviewsAvailable() throws Exception {
        TsvCourseCatalogue catalog = TsvCourseCatalogue.bundledDemo();
        ReviewRepository reviews = code -> {
            if ("MAT137Y1".equals(code)) {
                throw new DataAccessException("Test review store unavailable");
            }
            return List.of(new Review(5, 2, 3), new Review(4, 4, 4));
        };
        String source = "Synthetic demonstration reviews";
        ViewManager shell = open(new AppBuilder(catalog, catalog, "Offline catalog", reviews, source, new InMemoryReviewRepository()));
        try {
            CompareCoursesView compare = startComparison(shell);
            awaitStats(compare, 2, "4.50", "3.00", "3.50");
            onEdt(() -> {
                assertTrue(hasStats(compare, "Second", "Unavailable", "Unavailable", "Unavailable", "Unavailable"));
                assertTrue(children(compare, JLabel.class).stream().anyMatch(label -> label.getText().contains(source)));
                for (Dimension size : List.of(new Dimension(1024, 768), new Dimension(1280, 720),
                        new Dimension(1440, 900), new Dimension(1920, 1080))) {
                    shell.setSize(size);
                    layout(shell);
                    for (String name : List.of("Enjoyment", "Difficulty", "Workload")) {
                        List<Component> values = children(compare, JLabel.class).stream().filter(label -> name.equals(label.getText()))
                                .map(JLabel::getLabelFor).collect(Collectors.toList());
                        assertEquals(2, values.size());
                        assertTrue(values.get(0).getWidth() > 0);
                        assertEquals(SwingUtilities.convertPoint(values.get(0), 0, 0, shell).y,
                                SwingUtilities.convertPoint(values.get(1), 0, 0, shell).y);
                    }
                    List<JPanel> cards = children(compare, JPanel.class).stream().filter(panel ->
                            "First course results".equals(panel.getAccessibleContext().getAccessibleName())
                            || "Second course results".equals(panel.getAccessibleContext().getAccessibleName()))
                            .collect(Collectors.toList());
                    assertEquals(2, cards.size());
                    assertTrue(cards.get(0).getWidth() > 0);
                    assertEquals(cards.get(0).getWidth(), cards.get(1).getWidth());
                }
                return null;
            });
        }
        finally {
            close(shell);
        }
    }

    private static void layout(Container parent) {
        parent.doLayout();
        for (Component child : parent.getComponents()) {
            if (child instanceof Container) {
                layout((Container) child);
            }
        }
    }

    @Test
    void configuredApplicationRefreshesTheDisplayedPairAndReopensItsReviews(@TempDir Path directory) throws Exception {
        Path catalog = directory.resolve("courses.tsv");
        try (InputStream source = getClass().getResourceAsStream("/demo-courses.tsv")) {
            Files.copy(source, catalog);
        }
        Path file = directory.resolve("reviews.json");
        String oldCatalog = System.setProperty("catalogue.path", catalog.toString());
        String oldSaved = System.setProperty("savedcourses.path", directory.resolve("saved.json").toString());
        String oldReviews = System.setProperty("reviews.path", file.toString());
        try {
            ViewManager shell = open(AppBuilder.configured());
            try {
                CompareCoursesView compare = startComparison(shell);
                awaitStats(compare, 0, "N/A", "N/A", "N/A");
                selectProfile(shell, "Reviewer One");
                submitReview(shell, "5", "2", "1");
                navigate(shell, "Compare courses");
                awaitStats(compare, 1, "5.00", "2.00", "1.00");

                // Leave an unsubmitted edit in the second input. The displayed pair still includes MAT137Y1.
                onEdt(() -> {
                    children(compare, JTextField.class).get(1).setText("CSC148H1");
                    return null;
                });
                selectProfile(shell, "Reviewer Two");
                submitReview(shell, "3", "4", "3");
                navigate(shell, "Compare courses");
                awaitStats(compare, 2, "4.00", "3.00", "2.00");
                onEdt(() -> {
                    assertEquals(" csc207h1 ", children(compare, JTextField.class).get(0).getText());
                    assertEquals("CSC148H1", children(compare, JTextField.class).get(1).getText());
                    String right = children(compare, JTextPane.class).get(1).getText();
                    assertTrue(right.contains("MAT137Y1"));
                    assertTrue(hasStats(compare, "Second", "0", "N/A", "N/A", "N/A"));
                    return null;
                });
            } finally {
                close(shell);
            }

            ViewManager restarted = open(AppBuilder.configured());
            try {
                CompareCoursesView compare = startComparison(restarted);
                awaitStats(compare, 2, "4.00", "3.00", "2.00");
                selectProfile(restarted, "Reviewer Three");
                submitReview(restarted, "4", "3", "2");
                Files.writeString(file, "truncated");
                navigate(restarted, "Compare courses");
                awaitUi(() -> button(compare, "Compare").isEnabled()
                        && hasStats(compare, "First", "Unavailable", "Unavailable", "Unavailable", "Unavailable")
                        && hasStats(compare, "Second", "Unavailable", "Unavailable", "Unavailable", "Unavailable"));
                assertEquals("truncated", Files.readString(file));
            } finally {
                close(restarted);
            }
        } finally {
            restoreProperty("catalogue.path", oldCatalog);
            restoreProperty("reviews.path", oldReviews);
            restoreProperty("savedcourses.path", oldSaved);
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void failedRefreshClearsOldColumnsEvenAfterReattachingTheView(boolean unexpected) throws Exception {
        TsvCourseCatalogue catalog = TsvCourseCatalogue.bundledDemo();
        InMemoryReviewRepository reviews = new InMemoryReviewRepository();
        AtomicBoolean failing = new AtomicBoolean();
        ViewManager shell = open(new AppBuilder(catalog, code -> {
            if (failing.get()) {
                if (unexpected) {
                    throw new IllegalStateException("Worker failure");
                }
                throw new DataAccessException("Catalog offline");
            }
            return catalog.findByCode(code);
        }, "Local catalog", reviews, "Test reviews", reviews));
        try {
            CompareCoursesView compare = startComparison(shell);
            awaitStats(compare, 0, "N/A", "N/A", "N/A");
            submitReview(shell, "5", "2", "1");
            failing.set(true);
            navigate(shell, "Compare courses");
            String error = unexpected ? "Comparison could not finish" : "Could not look up CSC207H1";
            awaitUi(() -> button(compare, "Compare").isEnabled() && children(compare, JLabel.class).stream()
                    .anyMatch(label -> label.getText().contains(error)));
            onEdt(() -> {
                shell.getParent().removeNotify();
                shell.getParent().addNotify();
                assertResultsCleared(compare);
                assertTrue(children(compare, JLabel.class).stream().anyMatch(label -> label.getText().contains(error)));
                assertEquals("MAT137Y1", children(compare, JTextField.class).get(1).getText());
                return null;
            });
            failing.set(false);
            selectProfile(shell, "Reviewer Two");
            submitReview(shell, "3", "4", "3");
            navigate(shell, "Compare courses");
            awaitStats(compare, 2, "4.00", "3.00", "2.00");
        } finally {
            close(shell);
        }
    }

    @Test
    void reviewSavedDuringComparisonTriggersAnotherReadWithoutBlockingNavigation() throws Exception {
        TsvCourseCatalogue catalog = TsvCourseCatalogue.bundledDemo();
        InMemoryReviewRepository reviews = new InMemoryReviewRepository();
        CountDownLatch snapshotTaken = new CountDownLatch(1);
        CountDownLatch finishLookup = new CountDownLatch(1);
        ReviewRepository delayed = code -> {
            assertFalse(SwingUtilities.isEventDispatchThread());
            List<Review> snapshot = reviews.findByCourseCode(code);
            if (snapshotTaken.getCount() > 0) {
                snapshotTaken.countDown();
                try {
                    assertTrue(finishLookup.await(5, TimeUnit.SECONDS));
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    throw new DataAccessException("Interrupted test lookup", ex);
                }
            }
            return snapshot;
        };
        ViewManager shell = open(new AppBuilder(catalog, catalog, "Local catalog", delayed, "Test reviews", reviews));
        try {
            CompareCoursesView compare = startComparison(shell);
            assertTrue(snapshotTaken.await(5, TimeUnit.SECONDS));
            submitReview(shell, "5", "2", "1");
            navigate(shell, "Compare courses");
            assertFalse(onEdt(() -> button(compare, "Compare").isEnabled()));
            finishLookup.countDown();
            awaitStats(compare, 1, "5.00", "2.00", "1.00");
        } finally {
            finishLookup.countDown();
            close(shell);
        }
    }

    @Test
    void submittedReviewAppearsInCourseComparison() throws Exception {
        TsvCourseCatalogue catalog = new TsvCourseCatalogue(() -> getClass().getResourceAsStream("/demo-courses.tsv"));
        InMemoryReviewRepository reviews = new InMemoryReviewRepository();
        ViewManager shell = open(new AppBuilder(catalog, catalog, "Local catalog", reviews, "Test reviews", reviews));
        try {
            SubmitReviewView submit = onEdt(() -> children(shell, SubmitReviewView.class).get(0));
            onEdt(() -> {
                List<JTextField> fields = children(submit, JTextField.class);
                fields.get(0).setText("CSC207H1");
                ReviewFormDriver.fill(submit, "4", "4", "4");
                button(submit, "Submit review").doClick(0);
                return null;
            });
            awaitUi(() -> button(submit, "Submit review").isEnabled()
                    && children(submit, JLabel.class).stream()
                    .anyMatch(label -> label.getText().contains("Review submitted")));
            onEdt(() -> {
                button(shell, "Compare courses").doClick(0);
                CompareCoursesView compare = children(shell, CompareCoursesView.class).get(0);
                List<JTextField> fields = children(compare, JTextField.class);
                fields.get(0).setText("CSC207H1");
                fields.get(1).setText("MAT137Y1");
                button(compare, "Compare").doClick(0);
                return null;
            });
            CompareCoursesView compare = onEdt(() -> children(shell, CompareCoursesView.class).get(0));
            awaitStats(compare, 1, "4.00", "4.00", "4.00");
        }
        finally {
            close(shell);
        }
    }

    @Test
    void searchAndCompareShareOneOfflineCatalogAndKeepTheirStateAcrossNavigation() throws Exception {
        TsvCourseCatalogue catalog = new TsvCourseCatalogue(() -> getClass().getResourceAsStream("/demo-courses.tsv"));
        ViewManager shell = open(new AppBuilder(catalog, catalog, "Local catalog",
                code -> List.of(new Review(5, 4, 3)), "Test reviews", new InMemoryReviewRepository()));
        try {
            CourseBrowser search = onEdt(() -> children(shell, CourseBrowser.class).get(0));
            CompareCoursesView compare = onEdt(() -> children(shell, CompareCoursesView.class).get(0));
            awaitUi(() -> children(search, JList.class).get(0).getModel().getSize() == 8);
            onEdt(() -> {
                assertTrue(search.isVisible());
                children(search, JList.class).get(0).setSelectedIndex(0);
                button(shell, "Compare courses").doClick(0);
                assertFalse(search.isVisible());
                assertTrue(compare.isVisible());
                List<JTextField> codes = children(compare, JTextField.class);
                codes.get(0).setText(" csc207h1 ");
                codes.get(1).setText("MAT137Y1");
                button(compare, "Compare").doClick(0);
                return null;
            });
            awaitUi(() -> button(compare, "Compare").isEnabled()
                    && children(compare, JTextPane.class).size() == 2
                    && children(compare, JTextPane.class).get(0).getText().contains("Software Design"));
            onEdt(() -> {
                List<JTextPane> results = children(compare, JTextPane.class);
                assertTrue(hasStats(compare, "First", "1", "5.00", "4.00", "3.00"));
                assertEquals(List.of("MAT137Y1", "Calculus with Proofs"),
                        results.get(1).getText().lines().limit(2).collect(Collectors.toList()));
                button(shell, "Find courses").doClick(0);
                assertTrue(search.isVisible());
                assertEquals(0, children(search, JList.class).get(0).getSelectedIndex());
                button(shell, "Compare courses").doClick(0);
                assertTrue(children(compare, JTextPane.class).get(0).getText().contains("CSC207H1"));
                children(compare, JTextField.class).get(1).setText("CSC207H1");
                button(compare, "Compare").doClick(0);
                return null;
            });
            awaitUi(() -> children(compare, JLabel.class).stream()
                    .anyMatch(label -> label.getText().equals("Choose two different courses.")));
            onEdt(() -> {
                assertResultsCleared(compare);
                return null;
            });
        }
        finally {
            close(shell);
        }
    }

    private static ViewManager open(AppBuilder builder) throws Exception {
        return onEdt(() -> {
            ViewManager views = builder.build();
            // Realize lightweight components so views subscribe even on a headless runner.
            JPanel host = new JPanel();
            host.setVisible(false);
            host.add(views);
            host.addNotify();
            return views;
        });
    }

    private static void close(ViewManager shell) throws Exception {
        onEdt(() -> {
            shell.getParent().removeNotify();
            return null;
        });
    }

    private static void navigate(ViewManager shell, String screen) throws Exception {
        onEdt(() -> {
            button(shell, screen).doClick(0);
            return null;
        });
    }

    private static CompareCoursesView startComparison(ViewManager shell) throws Exception {
        navigate(shell, "Compare courses");
        return onEdt(() -> {
            CompareCoursesView compare = children(shell, CompareCoursesView.class).get(0);
            List<JTextField> fields = children(compare, JTextField.class);
            fields.get(0).setText(" csc207h1 ");
            fields.get(1).setText("MAT137Y1");
            button(compare, "Compare").doClick(0);
            return compare;
        });
    }

    private static void submitReview(ViewManager shell, String enjoyment, String difficulty, String workload) throws Exception {
        navigate(shell, "Submit review");
        SubmitReviewView submit = onEdt(() -> {
            SubmitReviewView panel = children(shell, SubmitReviewView.class).get(0);
            List<JTextField> fields = children(panel, JTextField.class);
            fields.get(0).setText("CSC207H1");
            ReviewFormDriver.fill(panel, enjoyment, difficulty, workload);
            button(panel, "Submit review").doClick(0);
            return panel;
        });
        awaitUi(() -> button(submit, "Submit review").isEnabled() && children(submit, JLabel.class).stream()
                .anyMatch(label -> label.getText().equals("Review submitted for CSC207H1.")),
                () -> "Review status: " + children(submit, JLabel.class).stream()
                        .map(JLabel::getText).collect(java.util.stream.Collectors.joining(" | ")));
    }

    private static void selectProfile(ViewManager shell, String profile) throws Exception {
        onEdt(() -> {
            JComboBox<?> selector = children(shell, JComboBox.class).get(0);
            selector.setSelectedItem(profile);
            button(shell, "Use profile").doClick(0);
            return null;
        });
        awaitUi(() -> button(shell, "Use profile").isEnabled() && CourseFlowDriver.label(shell, "Active profile: " + profile));
    }

    private static void awaitStats(CompareCoursesView compare, int count, String enjoyment, String difficulty, String workload)
            throws Exception {
        awaitUi(() -> button(compare, "Compare").isEnabled()
                && hasStats(compare, "First", Integer.toString(count), enjoyment, difficulty, workload));
    }

    private static boolean hasStats(CompareCoursesView compare, String side, String count, String joy,
            String difficulty, String workload) {
        return children(compare, JPanel.class).stream()
                .filter(panel -> (side + " course results").equals(panel.getAccessibleContext().getAccessibleName()))
                .anyMatch(panel -> children(panel, JLabel.class).stream().anyMatch(label -> ("Reviews: " + count).equals(label.getText()))
                        && hasMetric(panel, "Enjoyment", joy) && hasMetric(panel, "Difficulty", difficulty)
                        && hasMetric(panel, "Workload", workload));
    }

    private static boolean hasMetric(JPanel card, String name, String value) {
        return children(card, JLabel.class).stream().filter(label -> name.equals(label.getText()))
                .map(JLabel::getLabelFor).filter(JLabel.class::isInstance).map(JLabel.class::cast)
                .anyMatch(label -> value.equals(label.getText())
                        && (label.getIcon() != null) == !("N/A".equals(value) || "Unavailable".equals(value)));
    }

    private static void assertResultsCleared(CompareCoursesView compare) {
        assertTrue(children(compare, JTextPane.class).isEmpty());
        assertTrue(children(compare, JLabel.class).stream().noneMatch(label -> "Review count".equals(
                label.getAccessibleContext().getAccessibleName())));
    }

    private static void restoreProperty(String key, String value) {
        if (value == null) {
            System.clearProperty(key);
        } else {
            System.setProperty(key, value);
        }
    }

    private static AbstractButton button(Container parent, String title) {
        return children(parent, AbstractButton.class).stream().filter(item -> title.equals(item.getText()))
                .findFirst().orElseThrow();
    }

    private static <T extends Component> List<T> children(Container parent, Class<T> type) {
        List<T> matches = new ArrayList<>();
        for (Component child : parent.getComponents()) {
            if (type.isInstance(child)) {
                matches.add(type.cast(child));
            }
            if (child instanceof Container) {
                matches.addAll(children((Container) child, type));
            }
        }
        return matches;
    }

    private static void awaitUi(BooleanSupplier condition) throws Exception {
        awaitUi(condition, () -> "Timed out waiting for the Swing worker to render");
    }

    private static void awaitUi(BooleanSupplier condition, java.util.function.Supplier<String> failureMessage) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!onEdt(condition::getAsBoolean)) {
            assertTrue(System.nanoTime() < deadline, failureMessage.get());
            Thread.sleep(10);
        }
    }

    private static <T> T onEdt(Callable<T> action) throws Exception {
        FutureTask<T> task = new FutureTask<>(action);
        SwingUtilities.invokeAndWait(task);
        return task.get();
    }
}
