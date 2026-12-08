package ratemycourse.app;

import java.awt.Component;
import java.awt.Container;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import javax.swing.AbstractButton;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import ratemycourse.dataaccess.InMemoryReviewRepository;
import ratemycourse.dataaccess.JsonSavedCourseRepository;
import ratemycourse.dataaccess.TsvCourseCatalogue;
import ratemycourse.entity.SavedCourseList;
import ratemycourse.usecase.gateway.CourseCatalog;
import ratemycourse.usecase.gateway.DataAccessException;
import ratemycourse.usecase.gateway.SavedCourseRepository;
import ratemycourse.view.CompareCoursesView;
import ratemycourse.view.CourseBrowser;
import ratemycourse.view.SavedCoursesView;
import ratemycourse.view.SubmitReviewView;
import ratemycourse.view.ViewManager;

import static org.junit.jupiter.api.Assertions.*;

class SavedCoursesIntegrationTest {
    @TempDir
    Path directory;
    private final TsvCourseCatalogue catalog = TsvCourseCatalogue.bundledDemo();

    @Test
    void savesFromSearchPreventsDuplicatesPreservesOrderAndNavigatesAllFourScreens() throws Exception {
        Path file = directory.resolve("saved.json");
        ViewManager shell = open(builder(new JsonSavedCourseRepository(file), catalog, "demo-profile"));
        try {
            CourseBrowser search = child(shell, CourseBrowser.class);
            awaitUi(() -> list(search).getModel().getSize() == 8 && button(search, "Search").isEnabled());
            edt(() -> {
                list(search).setSelectedIndex(0);
            assertTrue(button(search, "Save selected course").isEnabled());
                button(search, "Save selected course").doClick(0);
                return null;
            });
            SavedCoursesView saved = child(shell, SavedCoursesView.class);
            awaitReady(saved, "Saved CSC108H1.");
            assertTrue(edt(saved::isVisible));
            save(saved, " csc108h1 ");
            awaitReady(saved, "CSC108H1 is already saved.");
            save(saved, "CSC207H1");
            awaitReady(saved, "Saved CSC207H1.");
            assertEquals(List.of("CSC108H1", "CSC207H1"), new JsonSavedCourseRepository(file)
                    .load("demo-profile").getCourseCodes());
            edt(() -> {
                assertEquals(2, list(saved).getModel().getSize());
                list(saved).setSelectedIndex(1);
                assertTrue(savedInformation(saved).getText().contains("Faculty:"));
                assertEquals("https://artsci.calendar.utoronto.ca/search-courses",
                        button(saved, "View official listing").getToolTipText());
                return null;
            });
            navigate(shell, "Submit review");
            assertTrue(edt(() -> child(shell, SubmitReviewView.class).isVisible()));
            navigate(shell, "Compare courses");
            assertTrue(edt(() -> child(shell, CompareCoursesView.class).isVisible()));
            navigate(shell, "Find courses");
            assertEquals(0, edt(() -> list(search).getSelectedIndex()));
            navigate(shell, "Saved courses");
            awaitReady(saved, "2 saved courses.");
            assertEquals(1, edt(() -> list(saved).getSelectedIndex()));
            removeSelected(saved);
            awaitReady(saved, "Removed CSC207H1.");
            assertEquals(List.of("CSC108H1"), new JsonSavedCourseRepository(file).load("demo-profile").getCourseCodes());
        } finally {
            close(shell);
        }
    }

    @Test
    void configuredApplicationPersistsAcrossRebuildsAndSeparatesDemoProfiles() throws Exception {
        Path file = directory.resolve("saved.json");
        String oldMode = System.setProperty("catalogue.mode", "demo");
        String oldReviews = System.setProperty("reviews.path", directory.resolve("reviews.json").toString());
        String oldPath = System.setProperty("savedcourses.path", file.toString());
        String oldProfile = System.setProperty("profile.id", "Alice");
        String oldCatalog = System.getProperty("catalogue.path");
        System.clearProperty("catalogue.path");
        try {
            ViewManager first = open(AppBuilder.configured());
            try {
                selectProfile(first, "Alice");
                navigate(first, "Saved courses");
                SavedCoursesView saved = child(first, SavedCoursesView.class);
                awaitReady(saved, "No saved courses.");
                save(saved, "CSC207H1");
                awaitReady(saved, "Saved CSC207H1.");
                selectProfile(first, "Lucas");
            } finally {
                close(first);
            }
            System.clearProperty("profile.id");
            ViewManager restarted = open(AppBuilder.configured());
            try {
                assertTrue(edt(() -> CourseFlowDriver.label(restarted, "Active profile: Lucas")));
                javax.swing.JComboBox<?> dropdown = edt(() -> child(restarted, javax.swing.JComboBox.class));
                assertEquals(3, edt(dropdown::getItemCount));
                navigate(restarted, "Saved courses");
                awaitReady(child(restarted, SavedCoursesView.class), "No saved courses.");
                selectProfile(restarted, "Alice");
                navigate(restarted, "Saved courses");
                SavedCoursesView saved = child(restarted, SavedCoursesView.class);
                awaitReady(saved, "1 saved course.");
                assertTrue(edt(() -> list(saved).getModel().getElementAt(0).toString().contains("Software Design")));
            } finally {
                close(restarted);
            }
            System.setProperty("profile.id", "Bob");
            ViewManager other = open(AppBuilder.configured());
            try {
                assertTrue(edt(() -> CourseFlowDriver.label(other, "Active profile: Bob")));
                navigate(other, "Saved courses");
                SavedCoursesView saved = child(other, SavedCoursesView.class);
                awaitReady(saved, "No saved courses.");
                save(saved, "MAT137Y1");
                awaitReady(saved, "Saved MAT137Y1.");
                edt(() -> {
                    list(saved).setSelectedIndex(0);
                    return null;
                });
                removeSelected(saved);
                awaitReady(saved, "No saved courses.");
            } finally {
                close(other);
            }
            assertEquals(List.of("CSC207H1"), new JsonSavedCourseRepository(file).load("Alice").getCourseCodes());
            assertTrue(new JsonSavedCourseRepository(file).load("Bob").getCourseCodes().isEmpty());
        } finally {
            restore("catalogue.mode", oldMode);
            restore("catalogue.path", oldCatalog);
            restore("savedcourses.path", oldPath);
            restore("reviews.path", oldReviews);
            restore("profile.id", oldProfile);
        }
    }

    @Test
    void profileSelectorCreatesProfilesAndKeepsSavedCoursesIsolated() throws Exception {
        Path file = directory.resolve("profiles.json");
        JsonSavedCourseRepository repository = new JsonSavedCourseRepository(file);
        ViewManager shell = open(builder(repository, catalog, "demo-profile"));
        try {
            SavedCoursesView saved = child(shell, SavedCoursesView.class);
            navigate(shell, "Saved courses");
            awaitReady(saved, "No saved courses.");
            selectProfile(shell, "Alice");
            awaitReady(saved, "No saved courses.");
            save(saved, "CSC207H1");
            awaitReady(saved, "Saved CSC207H1.");

            selectProfile(shell, "Bob");
            awaitReady(saved, "No saved courses.");
            save(saved, "MAT137Y1");
            awaitReady(saved, "Saved MAT137Y1.");

            selectProfile(shell, "Alice");
            awaitReady(saved, "1 saved course.");
            assertEquals(List.of("CSC207H1"), repository.load("Alice").getCourseCodes());
            assertEquals(List.of("MAT137Y1"), repository.load("Bob").getCourseCodes());
        } finally {
            close(shell);
        }
    }

    @Test
    void switchingProfilesDuringLoadClearsOldRowsBeforeTheRequestFinishes() throws Exception {
        JsonSavedCourseRepository repository = new JsonSavedCourseRepository(directory.resolve("switching.json"));
        repository.addIfAbsent("Alice", "CSC207H1");
        repository.addIfAbsent("Bob", "MAT137Y1");
        CountDownLatch lookupStarted = new CountDownLatch(1);
        CountDownLatch releaseLookup = new CountDownLatch(1);
        AtomicBoolean blockLookup = new AtomicBoolean();
        CourseCatalog delayedCatalog = code -> {
            if (blockLookup.get()) {
                lookupStarted.countDown();
                try {
                    assertTrue(releaseLookup.await(5, TimeUnit.SECONDS));
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    throw new DataAccessException("Catalog lookup interrupted.", exception);
                }
            }
            return catalog.findByCode(code);
        };
        ViewManager shell = open(builder(repository, delayedCatalog, "Alice"));
        try {
            SavedCoursesView saved = child(shell, SavedCoursesView.class);
            navigate(shell, "Saved courses");
            awaitReady(saved, "1 saved course.");
            assertTrue(edt(() -> list(saved).getModel().getElementAt(0).toString().contains("CSC207H1")));

            blockLookup.set(true);
            edt(() -> {
                list(saved).setSelectedIndex(0);
                assertTrue(savedInformation(saved).getText().contains("Faculty:"));
                button(saved, "Refresh").doClick(0);
                return null;
            });
            assertTrue(lookupStarted.await(5, TimeUnit.SECONDS), "The UC4 background load should be in progress.");
            selectProfile(shell, "Bob");
            edt(() -> {
                assertEquals(0, list(saved).getModel().getSize(), "Alice's rows must clear while her load is blocked.");
                assertEquals("", savedInformation(saved).getText());
                assertTrue(children(saved, AbstractButton.class).stream()
                        .noneMatch(item -> "View official listing".equals(item.getText())));
                assertTrue(children(child(shell, SubmitReviewView.class), JLabel.class).stream()
                        .anyMatch(label -> "Reviewer: Bob".equals(label.getText())));
                assertTrue(children(saved, JLabel.class).stream()
                        .anyMatch(label -> "Active profile: Bob".equals(label.getText())));
                return null;
            });

            blockLookup.set(false);
            releaseLookup.countDown();
            awaitReady(saved, "1 saved course.");
            assertTrue(edt(() -> list(saved).getModel().getElementAt(0).toString().contains("MAT137Y1")));
        } finally {
            releaseLookup.countDown();
            close(shell);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing", "offline", "blank"})
    void retainsReferencesWithoutMetadataAndRemovesWithoutAnyCatalogLookup(String mode) throws Exception {
        JsonSavedCourseRepository repository = new JsonSavedCourseRepository(directory.resolve("saved.json"));
        repository.addIfAbsent("Alice", "CSC207H1");
        AtomicBoolean forbidLookup = new AtomicBoolean();
        CourseCatalog failing = code -> {
            assertFalse(SwingUtilities.isEventDispatchThread());
            assertFalse(forbidLookup.get(), "Removal must not query metadata");
            if (mode.equals("offline")) {
                throw new DataAccessException("Offline");
            }
            if (mode.equals("blank")) {
                return Optional.of(new ratemycourse.entity.Course(code, "", "", null, List.of()));
            }
            return Optional.empty();
        };
        ViewManager shell = open(builder(repository, failing, "Alice"));
        try {
            navigate(shell, "Saved courses");
            SavedCoursesView saved = child(shell, SavedCoursesView.class);
            awaitReady(saved, "1 saved course.");
            edt(() -> {
                list(saved).setSelectedIndex(0);
                String details = savedInformation(saved).getText();
                assertTrue(details.contains("Your saved reference is retained"));
                return null;
            });
            assertEquals(List.of("CSC207H1"), repository.load("Alice").getCourseCodes());
            forbidLookup.set(true);
            removeSelected(saved);
            awaitReady(saved, "Removed CSC207H1.");
            assertTrue(repository.load("Alice").getCourseCodes().isEmpty());
        } finally {
            close(shell);
        }
    }

    @Test
    void displaysCatalogValidationAndStorageFailuresAndRecoversWithoutDiscardingData() throws Exception {
        Path file = directory.resolve("saved.json");
        JsonSavedCourseRepository repository = new JsonSavedCourseRepository(file);
        AtomicBoolean offline = new AtomicBoolean(true);
        ViewManager shell = open(builder(repository, code -> {
            if (offline.get()) {
                throw new DataAccessException("Offline");
            }
            return catalog.findByCode(code);
        }, "Alice"));
        try {
            SavedCoursesView saved = child(shell, SavedCoursesView.class);
            save(saved, "CSC207H1");
            awaitReady(saved, "catalog is unavailable");
            assertFalse(Files.exists(file));
            offline.set(false);
            save(saved, "invalid");
            awaitReady(saved, "full course code");
            save(saved, "ZZZ999H1");
            awaitReady(saved, "was not found");
            save(saved, "CSC207H1");
            awaitReady(saved, "Saved CSC207H1.");
            String valid = Files.readString(file);
            Files.writeString(file, "damaged");
            edt(() -> {
                button(saved, "Refresh").doClick(0);
                return null;
            });
            awaitReady(saved, "Could not load saved courses");
            assertEquals(1, edt(() -> list(saved).getModel().getSize()));
            save(saved, "MAT137Y1");
            awaitReady(saved, "Could not save saved courses");
            edt(() -> {
                list(saved).setSelectedIndex(0);
                return null;
            });
            removeSelected(saved);
            awaitReady(saved, "Could not remove saved courses");
            assertEquals("damaged", Files.readString(file));
            Files.writeString(file, valid);
            edt(() -> {
                button(saved, "Refresh").doClick(0);
                return null;
            });
            awaitReady(saved, "1 saved course.");
        } finally {
            close(shell);
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void slowStorageOrNetworkKeepsNavigationResponsiveAndDoesNotDropSearchSave(boolean slowStorage) throws Exception {
        JsonSavedCourseRepository delegate = new JsonSavedCourseRepository(directory.resolve("saved.json"));
        delegate.addIfAbsent("Alice", "MAT137Y1");
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AtomicBoolean delay = new AtomicBoolean(true);
        Runnable block = () -> {
            assertFalse(SwingUtilities.isEventDispatchThread());
            if (delay.compareAndSet(true, false)) {
                entered.countDown();
                try {
                    assertTrue(release.await(5, TimeUnit.SECONDS));
                } catch (InterruptedException exception) {
                    throw new AssertionError(exception);
                }
            }
        };
        SavedCourseRepository repository = new SavedCourseRepository() {
            public SavedCourseList load(String profile) throws DataAccessException {
                if (slowStorage) {
                    block.run();
                }
                return delegate.load(profile);
            }

            public boolean addIfAbsent(String profile, String code) throws DataAccessException {
                assertFalse(SwingUtilities.isEventDispatchThread());
                return delegate.addIfAbsent(profile, code);
            }

            public boolean removeIfPresent(String profile, String code) throws DataAccessException {
                assertFalse(SwingUtilities.isEventDispatchThread());
                return delegate.removeIfPresent(profile, code);
            }
        };
        ViewManager shell = open(builder(repository, code -> {
            if (!slowStorage) {
                block.run();
            }
            return catalog.findByCode(code);
        }, "Alice"));
        try {
            CourseBrowser search = child(shell, CourseBrowser.class);
            awaitUi(() -> list(search).getModel().getSize() == 8 && button(search, "Search").isEnabled());
            navigate(shell, "Saved courses");
            assertTrue(entered.await(5, TimeUnit.SECONDS));
            SavedCoursesView saved = child(shell, SavedCoursesView.class);
            assertFalse(edt(() -> button(saved, "Refresh").isEnabled()));
            navigate(shell, "Compare courses");
            navigate(shell, "Submit review");
            navigate(shell, "Find courses");
            edt(() -> {
                list(search).setSelectedIndex(0);
                assertTrue(button(search, "Save selected course").isEnabled());
                button(search, "Save selected course").doClick(0);
                return null;
            });
            release.countDown();
            awaitReady(saved, "Saved CSC108H1.");
            assertEquals(List.of("MAT137Y1", "CSC108H1"), delegate.load("Alice").getCourseCodes());
        } finally {
            release.countDown();
            close(shell);
        }
    }

    @Test
    void unexpectedWorkerFailureReenablesControlsAndCanRetryAfterReattachment() throws Exception {
        AtomicBoolean broken = new AtomicBoolean(true);
        ViewManager shell = open(builder(new JsonSavedCourseRepository(directory.resolve("saved.json")), code -> {
            if (broken.get()) {
                throw new IllegalStateException("Unexpected failure");
            }
            return catalog.findByCode(code);
        }, "Alice"));
        try {
            SavedCoursesView saved = child(shell, SavedCoursesView.class);
            save(saved, "CSC207H1");
            awaitReady(saved, "operation could not finish");
            edt(() -> {
                saved.removeNotify();
                saved.addNotify();
                return null;
            });
            broken.set(false);
            save(saved, "CSC207H1");
            awaitReady(saved, "Saved CSC207H1.");
        } finally {
            close(shell);
        }
    }

    private AppBuilder builder(SavedCourseRepository repository, CourseCatalog lookup, String profile) {
        InMemoryReviewRepository reviews = new InMemoryReviewRepository();
        return new AppBuilder(catalog, lookup, "Offline test catalog", reviews, "Test reviews", reviews, repository, profile);
    }

    private static ViewManager open(AppBuilder builder) throws Exception {
        return edt(() -> {
            ViewManager shell = builder.build();
            JPanel host = new JPanel();
            host.setVisible(false);
            host.add(shell);
            host.addNotify();
            return shell;
        });
    }

    private static void close(ViewManager shell) throws Exception {
        edt(() -> {
            shell.getParent().removeNotify();
            return null;
        });
    }

    private static void save(SavedCoursesView view, String code) throws Exception {
        edt(() -> {
            child(view, JTextField.class).setText(code);
            button(view, "Save course").doClick(0);
            return null;
        });
    }

    private static void removeSelected(SavedCoursesView view) throws Exception {
        edt(() -> {
            button(view, "Remove selected course").doClick(0);
            return null;
        });
    }

    private static void selectProfile(ViewManager shell, String profile) throws Exception {
        edt(() -> {
            ((javax.swing.JComboBox<?>) child(shell, javax.swing.JComboBox.class)).setSelectedItem(profile);
            button(shell, "Use profile").doClick(0);
            return null;
        });
        awaitUi(() -> button(shell, "Use profile").isEnabled() && CourseFlowDriver.label(shell, "Active profile: " + profile));
    }

    private static void navigate(ViewManager shell, String name) throws Exception {
        edt(() -> {
            button(shell, name).doClick(0);
            return null;
        });
    }

    private static void awaitReady(SavedCoursesView view, String message) throws Exception {
        awaitUi(() -> button(view, "Refresh").isEnabled() && children(view, JLabel.class).stream()
                .anyMatch(label -> label.getText().contains(message)));
    }

    private static JTextArea savedInformation(Container parent) {
        return children(parent, JTextArea.class).stream()
                .filter(area -> "Saved course information".equals(area.getAccessibleContext().getAccessibleName()))
                .findFirst().orElseThrow();
    }

    private static JList<?> list(Container parent) {
        return child(parent, JList.class);
    }

    private static AbstractButton button(Container parent, String name) {
        return children(parent, AbstractButton.class).stream().filter(item -> name.equals(item.getText())).findFirst().orElseThrow();
    }

    private static <T extends Component> T child(Container parent, Class<T> type) {
        return children(parent, type).get(0);
    }

    private static <T extends Component> List<T> children(Container parent, Class<T> type) {
        List<T> matches = new ArrayList<>();
        for (Component item : parent.getComponents()) {
            if (type.isInstance(item)) {
                matches.add(type.cast(item));
            }
            if (item instanceof Container) {
                matches.addAll(children((Container) item, type));
            }
        }
        return matches;
    }

    private static void awaitUi(BooleanSupplier condition) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!edt(condition::getAsBoolean)) {
            assertTrue(System.nanoTime() < deadline, "Timed out waiting for saved-course display");
            Thread.sleep(10);
        }
    }

    private static <T> T edt(Callable<T> action) throws Exception {
        FutureTask<T> task = new FutureTask<>(action);
        SwingUtilities.invokeAndWait(task);
        return task.get(3, TimeUnit.SECONDS);
    }

    private static void restore(String property, String previous) {
        if (previous == null) {
            System.clearProperty(property);
        } else {
            System.setProperty(property, previous);
        }
    }
}
