package ratemycourse.app;

import java.net.URI;
import java.util.Set;
import java.util.function.Consumer;
import java.util.concurrent.ForkJoinPool;
import ratemycourse.interfaceadapter.inspectreviews.ReviewsController;
import ratemycourse.interfaceadapter.inspectreviews.ReviewsViewModel;
import ratemycourse.usecase.gateway.DataAccessException;
import ratemycourse.usecase.gateway.ReviewDetailsRepository;
import ratemycourse.usecase.inspectreviews.InspectReviews;
import ratemycourse.usecase.inspectreviews.InspectReviewsInteractor;
import ratemycourse.usecase.search.CourseSelection;
import ratemycourse.view.CourseInspectorActions;
import ratemycourse.view.ReviewInspector;
import java.nio.file.Path;
import javax.swing.SwingUtilities;
import ratemycourse.dataaccess.HttpCourseCatalog;
import ratemycourse.dataaccess.JsonProfileRepository;
import ratemycourse.dataaccess.JsonReviewRepository;
import ratemycourse.dataaccess.JsonSavedCourseRepository;
import ratemycourse.dataaccess.InMemorySavedCourseRepository;
import ratemycourse.dataaccess.TsvCourseCatalogue;
import ratemycourse.entity.ProfileDirectory;
import ratemycourse.interfaceadapter.ViewManagerModel;
import ratemycourse.interfaceadapter.ViewManagerModel.Screen;
import ratemycourse.interfaceadapter.compare.CompareCoursesController;
import ratemycourse.interfaceadapter.compare.CompareCoursesPresenter;
import ratemycourse.interfaceadapter.compare.CompareCoursesViewModel;
import ratemycourse.interfaceadapter.search.SearchController;
import ratemycourse.interfaceadapter.search.SearchPresenter;
import ratemycourse.interfaceadapter.search.SearchViewModel;
import ratemycourse.interfaceadapter.savedcourses.SavedCoursesController;
import ratemycourse.interfaceadapter.savedcourses.SavedCoursesPresenter;
import ratemycourse.interfaceadapter.savedcourses.SavedCoursesViewModel;
import ratemycourse.interfaceadapter.submitreview.SubmitReviewController;
import ratemycourse.interfaceadapter.submitreview.SubmitReviewPresenter;
import ratemycourse.interfaceadapter.submitreview.SubmitReviewViewModel;
import ratemycourse.usecase.compare.CompareCoursesInteractor;
import ratemycourse.usecase.gateway.CourseCatalog;
import ratemycourse.usecase.gateway.CourseSearchCatalog;
import ratemycourse.usecase.gateway.ReviewRepository;
import ratemycourse.usecase.gateway.ReviewSubmissionRepository;
import ratemycourse.usecase.gateway.SavedCourseRepository;
import ratemycourse.usecase.profile.ManageProfiles;
import ratemycourse.usecase.profile.SelectProfile;
import ratemycourse.usecase.savedcourses.SavedCoursesInteractor;
import ratemycourse.usecase.search.SearchCourses;
import ratemycourse.usecase.submitreview.SubmitReviewInteractor;
import ratemycourse.view.CompareCoursesView;
import ratemycourse.view.CourseBrowser;
import ratemycourse.view.ViewManager;
import ratemycourse.view.SubmitReviewView;
import ratemycourse.view.SavedCoursesView;
import ratemycourse.profile.ActiveProfile;

/** Connects each view to its engine and supplies the application's shared data sources. */
public final class AppBuilder {
    static final String DEMO_REVIEWS = "DEMO (fictional in-memory reviews)";
    static final String SYNTHETIC_REVIEWS = "Synthetic demonstration reviews";
    private final CourseSearchCatalog searchCatalog;
    private final CourseCatalog lookupCatalog;
    private final ReviewRepository reviews;
    private final ReviewSubmissionRepository reviewSubmissions;
    private final String catalogLabel;
    private final String reviewLabel;
    private final SavedCourseRepository savedCourses;
    private final SelectProfile profiles;
    private final ManageProfiles.Startup startup;

    public AppBuilder(CourseSearchCatalog searchCatalog, CourseCatalog lookupCatalog, String catalogLabel,
            ReviewRepository reviews, String reviewLabel, ReviewSubmissionRepository reviewSubmissions) {
        this(searchCatalog, lookupCatalog, catalogLabel, reviews, reviewLabel, reviewSubmissions,
                new InMemorySavedCourseRepository(), ProfileDirectory.DEFAULT);
    }

    public AppBuilder(CourseSearchCatalog searchCatalog, CourseCatalog lookupCatalog, String catalogLabel,
            ReviewRepository reviews, String reviewLabel, ReviewSubmissionRepository reviewSubmissions,
            SavedCourseRepository savedCourses, String demoProfile) {
        this(searchCatalog, lookupCatalog, catalogLabel, reviews, reviewLabel, reviewSubmissions, savedCourses, SelectProfile.IN_MEMORY,
                new ManageProfiles.Startup(ProfileDirectory.initial().merge(Set.of(), demoProfile), ""));
    }

    private AppBuilder(CourseSearchCatalog searchCatalog, CourseCatalog lookupCatalog, String catalogLabel,
            ReviewRepository reviews, String reviewLabel, ReviewSubmissionRepository reviewSubmissions,
            SavedCourseRepository savedCourses, SelectProfile profiles, ManageProfiles.Startup startup) {
        this.searchCatalog = searchCatalog;
        this.lookupCatalog = lookupCatalog;
        this.catalogLabel = catalogLabel;
        this.reviews = reviews;
        this.reviewLabel = reviewLabel;
        this.reviewSubmissions = reviewSubmissions;
        this.savedCourses = savedCourses;
        this.profiles = profiles;
        this.startup = startup;
    }

    public static AppBuilder configured() {
        boolean synthetic = Boolean.getBoolean("reviews.synthetic");
        String reviewLabel = synthetic ? SYNTHETIC_REVIEWS : "Locally saved reviews";
        String defaultPath = synthetic ? ".demo-data/2026-27/reviews.json" : "reviews.json";
        Path reviewPath = Path.of(System.getProperty("reviews.path", defaultPath));
        JsonReviewRepository reviewRepository = new JsonReviewRepository(reviewPath);
        String defaultSaved = synthetic ? ".demo-data/2026-27/saved-courses.json" : "saved-courses.json";
        Path savedPath = Path.of(System.getProperty("savedcourses.path", defaultSaved));
        JsonSavedCourseRepository savedRepository = new JsonSavedCourseRepository(savedPath);
        Path storage = System.getProperty("reviews.path") == null ? savedPath : reviewPath;
        Path registry = registryPath(storage, synthetic, reviewPath, savedPath);
        ManageProfiles profiles = new ManageProfiles(new JsonProfileRepository(registry), savedRepository, reviewRepository);
        ManageProfiles.Startup startup = profiles.restore(System.getProperty("profile.id"));
        String path = System.getProperty("catalogue.path");
        if (path != null || "demo".equals(System.getProperty("catalogue.mode"))) {
            TsvCourseCatalogue catalog = path == null ? TsvCourseCatalogue.bundledDemo() : TsvCourseCatalogue.fromFile(path);
            String label = path == null ? "Explicit offline demo — eight illustrative records" : "Explicit local TSV catalog";
            return new AppBuilder(catalog, catalog, label, reviewRepository, reviewLabel, reviewRepository,
                    savedRepository, profiles, startup);
        }
        String base = System.getProperty("catalogue.api");
        HttpCourseCatalog catalog = base == null ? new HttpCourseCatalog() : new HttpCourseCatalog(URI.create(base));
        return new AppBuilder(catalog, catalog, "UofT course API", reviewRepository, reviewLabel,
                reviewRepository, savedRepository, profiles, startup);
    }

    // Custom review and saved-course filenames can themselves be "profiles.json" or its lock filename.
    private static Path registryPath(Path storage, boolean synthetic, Path reviews, Path saved) {
        Path registry = storage.toAbsolutePath().normalize().resolveSibling(synthetic ? "demo-profiles.json" : "profiles.json");
        Path reviewFile = reviews.toAbsolutePath().normalize();
        Path savedFile = saved.toAbsolutePath().normalize();
        while (registry.equals(reviewFile) || registry.equals(savedFile)
                || registry.resolveSibling(registry.getFileName() + ".lock").equals(reviewFile)
                || registry.resolveSibling(registry.getFileName() + ".lock").equals(savedFile)) {
            registry = registry.resolveSibling("local-" + registry.getFileName());
        }
        return registry;
    }

    /** Build on the Swing event-dispatch thread. */
    public ViewManager build() {
        ViewManagerModel navigation = new ViewManagerModel();
        ActiveProfile activeProfile = new ActiveProfile(startup.directory);
        ViewManager views = new ViewManager(navigation, activeProfile, SYNTHETIC_REVIEWS.equals(reviewLabel) ? reviewLabel : "",
                profiles, startup.message);
        SavedCoursesViewModel savedModel = new SavedCoursesViewModel();
        savedModel.setActiveProfile(activeProfile.getId());
        SavedCoursesPresenter savedPresenter = new SavedCoursesPresenter(savedModel);
        SavedCoursesController savedController = new SavedCoursesController(
                new SavedCoursesInteractor(savedCourses, lookupCatalog, savedPresenter), activeProfile,
                savedPresenter::unexpectedFailure);
        CourseSelection selection = new CourseSelection(searchCatalog);
        ReviewDetailsRepository details = reviews instanceof ReviewDetailsRepository ? (ReviewDetailsRepository) reviews : code -> {
            throw new DataAccessException("This review source supplies ratings only.");
        };
        InspectReviews inspect = new InspectReviewsInteractor(details);

        CompareCoursesViewModel compareModel = new CompareCoursesViewModel(reviewLabel);
        CompareCoursesController compare = comparisonController(lookupCatalog, reviews, compareModel);
        CompareCoursesView comparison = new CompareCoursesView(compare, compareModel, catalogLabel, selection,
                inspector(inspect, ReviewInspector.Mode.LIST_ONLY), inspector(inspect, ReviewInspector.Mode.LIST_ONLY));
        SubmitReviewViewModel reviewModel = new SubmitReviewViewModel();
        SubmitReviewPresenter reviewPresenter = new SubmitReviewPresenter(reviewModel);
        SubmitReviewController reviewController = new SubmitReviewController(
                new SubmitReviewInteractor(lookupCatalog, reviewSubmissions, reviewPresenter), activeProfile);
        SubmitReviewView submission = new SubmitReviewView(reviewController, reviewModel, selection);
        Consumer<String> startComparison = code -> {
            comparison.startFrom(code);
            navigation.navigateTo(Screen.COMPARE);
        };
        Consumer<String> startReview = code -> {
            navigation.navigateTo(Screen.SUBMIT_REVIEW);
            submission.startFrom(code);
        };
        ReviewInspector savedReviews = inspector(inspect, ReviewInspector.Mode.WITH_SUMMARY);
        ReviewInspector searchReviews = inspector(inspect, ReviewInspector.Mode.WITH_SUMMARY);
        SavedCoursesView savedView = new SavedCoursesView(savedController, savedModel, activeProfile.getId(), selection,
                new CourseInspectorActions(startComparison, startReview), savedReviews);
        SearchViewModel searchModel = new SearchViewModel();
        SearchCourses search = new SearchCourses(searchCatalog, new SearchPresenter(searchModel));
        CourseBrowser browser = new CourseBrowser(new SearchController(search), searchModel, catalogLabel, code -> {
            savedView.saveCourse(code);
            navigation.navigateTo(Screen.SAVED_COURSES);
        }, new CourseInspectorActions(startComparison, startReview), searchReviews);
        submission.onViewReviews(code -> {
            navigation.navigateTo(Screen.SEARCH);
            browser.openCourse(code);
        });
        views.addView(Screen.SEARCH, browser);
        views.addView(Screen.COMPARE, comparison);
        views.addView(Screen.SUBMIT_REVIEW, submission);
        views.addView(Screen.SAVED_COURSES, savedView);
        reviewModel.addListener(event -> {
            SubmitReviewViewModel.State state = (SubmitReviewViewModel.State) event.getNewValue();
            if (state.success) {
                SwingUtilities.invokeLater(() -> {
                    searchReviews.refresh(state.courseCode);
                    savedReviews.refresh(state.courseCode);
                    comparison.reviewsChanged();
                });
            }
        });
        navigation.addListener(event -> {
            if (event.getNewValue() == Screen.COMPARE) {
                comparison.refreshIfNeeded();
            }
            if (event.getNewValue() == Screen.SAVED_COURSES) {
                savedView.refresh();
            }
        });
        activeProfile.addListener(event -> {
            savedModel.setActiveProfile(activeProfile.getId());
            submission.profileChanged();
            SwingUtilities.invokeLater(savedView::refresh);
        });
        return views;
    }

    private static ReviewInspector inspector(InspectReviews inspect, ReviewInspector.Mode mode) {
        ReviewsViewModel model = new ReviewsViewModel();
        return new ReviewInspector(new ReviewsController(inspect, model, ForkJoinPool.commonPool()), model, mode);
    }

    static CompareCoursesController comparisonController(CourseCatalog catalog, ReviewRepository reviews,
            CompareCoursesViewModel model) {
        CompareCoursesPresenter presenter = new CompareCoursesPresenter(model);
        return new CompareCoursesController(new CompareCoursesInteractor(catalog, reviews, presenter));
    }
}
