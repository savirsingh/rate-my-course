package ratemycourse.usecase.search;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import ratemycourse.entity.Course;
import ratemycourse.usecase.gateway.CourseSearchCatalog;
import ratemycourse.usecase.gateway.CourseSearchPage;
import ratemycourse.usecase.gateway.DataAccessException;

/** UC1 search rules. Text matching and ordinary pagination are delegated to the shared API gateway. */
public final class SearchCourses implements SearchInputBoundary {
    private final CourseSearchCatalog catalog;
    private final SearchOutputBoundary presenter;
    private FilteredResult cached;

    public SearchCourses(CourseSearchCatalog catalog, SearchOutputBoundary presenter) {
        this.catalog = Objects.requireNonNull(catalog);
        this.presenter = Objects.requireNonNull(presenter);
    }

    @Override
    public synchronized void execute(SearchRequest request) {
        Objects.requireNonNull(request);
        SearchResponse response;
        if (request.getQuery().length() > 200 || (!request.getDepartment().isEmpty()
                && !request.getDepartment().matches("[a-z]{2,5}"))) {
            presenter.present(SearchResponse.failure("Use a subject prefix such as CSC and at most 200 query characters.",
                    request));
            return;
        }
        if (request.isTitleOnly() && request.searchText().isEmpty()) {
            presenter.present(SearchResponse.failure("Enter a word or phrase after the title: prefix.", request));
            return;
        }
        try {
            if (request.getDepartment().isEmpty() && request.getYear() == 0
                    && !request.isTitleOnly() && !looksLikeCode(request.getQuery())) {
                CourseSearchPage page = catalog.search(request.getQuery(), request.getPage(), request.getPageSize());
                List<CourseData> courses = page.courses.stream().map(CourseData::new).collect(Collectors.toList());
                response = SearchResponse.success(courses, page.total, request);
            }
            else {
                response = filteredPage(request);
            }
        }
        catch (DataAccessException exception) {
            cached = null;
            response = SearchResponse.failure("Could not load the course catalog. " + exception.getMessage(), request);
        }
        presenter.present(response);
    }

    private SearchResponse filteredPage(SearchRequest request) throws DataAccessException {
        // The API has no subject/year parameters. Narrow its query first, then apply these local filters.
        if (request.isNewSearch() || cached == null || !cached.matches(request)) {
            cached = new FilteredResult(request, matchingCourses(catalog, request, Integer.MAX_VALUE));
        }
        long offset = ((long) request.getPage() - 1) * request.getPageSize();
        int from = (int) Math.min(offset, cached.courses.size());
        int to = Math.min(from + request.getPageSize(), cached.courses.size());
        return SearchResponse.success(cached.courses.subList(from, to), cached.courses.size(), request);
    }

    /** A picker can stop once it has enough code-prefix hits. UC1 needs the complete total before paginating. */
    static List<CourseData> matchingCourses(CourseSearchCatalog catalog, SearchRequest request, int prefixLimit)
            throws DataAccessException {
        String term = request.searchText();
        String prefix = term.toUpperCase(Locale.ROOT);
        boolean titleOnly = request.isTitleOnly();
        boolean numericCode = !titleOnly && term.matches("[a-z]{2,5}[0-9]{1,3}([a-z][0-9]?)?");
        boolean departmentFound = false;
        List<CourseData> codeMatches = new ArrayList<>();
        String query = term;
        if (query.isEmpty()) {
            query = request.getDepartment() + (request.getYear() == 0 ? "" : request.getYear());
        }
        List<CourseData> matches = new ArrayList<>();
        Set<String> codes = new HashSet<>();
        int expectedTotal = -1;
        int loaded = 0;
        int pageNumber = 1;
        do {
            CourseSearchPage page = catalog.search(query, pageNumber, 100);
            if ((expectedTotal != -1 && expectedTotal != page.total) || page.total > 100000
                    || page.total < 0 || (page.courses.isEmpty() && loaded < page.total)) {
                throw new DataAccessException("The catalog changed or returned an incomplete search. Please retry.");
            }
            expectedTotal = page.total;
            for (Course course : page.courses) {
                if (!codes.add(course.code)) {
                    throw new DataAccessException("The catalog returned duplicate courses. Please retry.");
                }
                CourseData data = new CourseData(course);
                boolean sameDepartment = !prefix.isEmpty() && data.getDepartment().equals(prefix);
                // Determine intent from the catalogue, even when a conflicting filter excludes every department row.
                departmentFound |= sameDepartment;
                if (request.includes(data) && (!titleOnly || SearchRequest.normalize(data.getName()).contains(term))) {
                    matches.add(data);
                    if (numericCode ? course.code.startsWith(prefix) : sameDepartment) {
                        codeMatches.add(data);
                    }
                }
            }
            loaded += page.courses.size();
            pageNumber++;
        } while (loaded < expectedTotal && (titleOnly ? matches.size() : codeMatches.size()) < prefixLimit);
        if (!titleOnly && (departmentFound || term.matches("[a-z]{2,5}[0-9]{1,2}"))) {
            matches = codeMatches;
        }
        if (looksLikeCode(request.getQuery())) {
            matches.sort(Comparator.comparingInt((CourseData course) -> rank(course.getCode(), prefix))
                    .thenComparing(CourseData::getCode));
        }
        return matches;
    }

    static int rank(String code, String prefix) {
        if (code.equals(prefix)) {
            return 0;
        }
        return code.startsWith(prefix) ? 1 : 2;
    }

    static boolean looksLikeCode(String query) {
        return query.matches("[a-z]{2,5}([0-9]{1,3}([a-z][0-9]?)?)?");
    }

    private static final class FilteredResult {
        private final SearchRequest request;
        private final List<CourseData> courses;

        private FilteredResult(SearchRequest request, List<CourseData> courses) {
            this.request = request;
            this.courses = List.copyOf(courses);
        }

        private boolean matches(SearchRequest next) {
            return request.getQuery().equals(next.getQuery())
                    && request.getDepartment().equals(next.getDepartment()) && request.getYear() == next.getYear();
        }
    }
}
