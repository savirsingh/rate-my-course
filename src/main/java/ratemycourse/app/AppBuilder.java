package ratemycourse.app;

import java.net.URI;
import java.nio.file.Path;
import javax.swing.SwingUtilities;
import ratemycourse.dataaccess.HttpCourseCatalog;
import ratemycourse.dataaccess.JsonReviewRepository;
import ratemycourse.dataaccess.JsonSavedCourseRepository;
import ratemycourse.dataaccess.InMemorySavedCourseRepository;
import ratemycourse.dataaccess.TsvCourseCatalogue;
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
import ratemycourse.usecase.savedcourses.SavedCoursesInteractor;
import ratemycourse.usecase.search.SearchCourses;
import ratemycourse.usecase.submitreview.SubmitReviewInteractor;
import ratemycourse.view.CompareCoursesView;
import ratemycourse.view.CourseBrowser;
import ratemycourse.view.ViewManager;
import ratemycourse.view.SubmitReviewView;
import ratemycourse.view.SavedCoursesView;

/** Connects each view to its engine and supplies the application's shared data sources. */
public final class AppBuilder {
    static final String DEMO_REVIEWS = "DEMO (fictional in-memory reviews)";
    private static final String LOCAL_REVIEWS = "Locally saved reviews";
    private final CourseSearchCatalog searchCatalog;
    private final CourseCatalog lookupCatalog;
    private final ReviewRepository reviews;
    private final ReviewSubmissionRepository reviewSubmissions;
    private final String catalogLabel;
    private final String reviewLabel;
    private final SavedCourseRepository savedCourses;
    private final String demoProfile;

    public AppBuilder(CourseSearchCatalog searchCatalog, CourseCatalog lookupCatalog, String catalogLabel,
            ReviewRepository reviews, String reviewLabel, ReviewSubmissionRepository reviewSubmissions) {
        this(searchCatalog, lookupCatalog, catalogLabel, reviews, reviewLabel, reviewSubmissions,
                new InMemorySavedCourseRepository(), "demo-profile");
    }

    public AppBuilder(CourseSearchCatalog searchCatalog, CourseCatalog lookupCatalog, String catalogLabel,
            ReviewRepository reviews, String reviewLabel, ReviewSubmissionRepository reviewSubmissions,
            SavedCourseRepository savedCourses, String demoProfile) {
        this.searchCatalog = searchCatalog;
        this.lookupCatalog = lookupCatalog;
        this.catalogLabel = catalogLabel;
        this.reviews = reviews;
        this.reviewLabel = reviewLabel;
        this.reviewSubmissions = reviewSubmissions;
        this.savedCourses = savedCourses;
        this.demoProfile = demoProfile;
    }

    public static AppBuilder configured() {
        JsonReviewRepository reviewRepository = new JsonReviewRepository(Path.of(System.getProperty("reviews.path", "reviews.json")));
        JsonSavedCourseRepository savedRepository = new JsonSavedCourseRepository(
                Path.of(System.getProperty("savedcourses.path", "saved-courses.json")));
        String profile = System.getProperty("profile.id", "demo-profile");
        String path = System.getProperty("catalogue.path");
        if (path != null || "demo".equals(System.getProperty("catalogue.mode"))) {
            TsvCourseCatalogue catalog = path == null ? TsvCourseCatalogue.bundledDemo() : TsvCourseCatalogue.fromFile(path);
            String label = path == null ? "Explicit offline demo — eight illustrative records" : "Explicit local TSV catalog";
            return new AppBuilder(catalog, catalog, label, reviewRepository, LOCAL_REVIEWS, reviewRepository, savedRepository, profile);
        }
        String base = System.getProperty("catalogue.api");
        HttpCourseCatalog catalog = base == null ? new HttpCourseCatalog() : new HttpCourseCatalog(URI.create(base));
        return new AppBuilder(catalog, catalog, "UofT course API", reviewRepository, LOCAL_REVIEWS,
                reviewRepository, savedRepository, profile);
    }

    /** Build on the Swing event-dispatch thread. */
    public ViewManager build() {
        ViewManagerModel navigation = new ViewManagerModel();
        ViewManager views = new ViewManager(navigation);
        SavedCoursesViewModel savedModel = new SavedCoursesViewModel();
        SavedCoursesPresenter savedPresenter = new SavedCoursesPresenter(savedModel);
        SavedCoursesController savedController = new SavedCoursesController(
                new SavedCoursesInteractor(savedCourses, lookupCatalog, savedPresenter), demoProfile,
                savedPresenter::unexpectedFailure);
        SavedCoursesView savedView = new SavedCoursesView(savedController, savedModel, demoProfile);
        SearchViewModel searchModel = new SearchViewModel();
        SearchCourses search = new SearchCourses(searchCatalog, new SearchPresenter(searchModel));
        views.addView(Screen.SEARCH, new CourseBrowser(new SearchController(search), searchModel, catalogLabel, code -> {
            savedView.saveCourse(code);
            navigation.navigateTo(Screen.SAVED_COURSES);
        }));

        CompareCoursesViewModel compareModel = new CompareCoursesViewModel(reviewLabel);
        CompareCoursesController compare = comparisonController(lookupCatalog, reviews, compareModel);
        CompareCoursesView comparison = new CompareCoursesView(compare, compareModel, catalogLabel);
        views.addView(Screen.COMPARE, comparison);
        SubmitReviewViewModel reviewModel = new SubmitReviewViewModel();
        SubmitReviewPresenter reviewPresenter = new SubmitReviewPresenter(reviewModel);
        SubmitReviewController reviewController = new SubmitReviewController(
                new SubmitReviewInteractor(lookupCatalog, reviewSubmissions, reviewPresenter));
        views.addView(Screen.SUBMIT_REVIEW, new SubmitReviewView(reviewController, reviewModel));
        views.addView(Screen.SAVED_COURSES, savedView);
        reviewModel.addListener(event -> {
            if (((SubmitReviewViewModel.State) event.getNewValue()).success) {
                SwingUtilities.invokeLater(comparison::reviewsChanged);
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
        return views;
    }

    static CompareCoursesController comparisonController(CourseCatalog catalog, ReviewRepository reviews,
            CompareCoursesViewModel model) {
        CompareCoursesPresenter presenter = new CompareCoursesPresenter(model);
        return new CompareCoursesController(new CompareCoursesInteractor(catalog, reviews, presenter));
    }
}
