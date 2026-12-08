package ratemycourse.usecase.search;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import ratemycourse.usecase.gateway.CourseSearchCatalog;
import ratemycourse.usecase.gateway.DataAccessException;

/** Suggestions are bounded. Exact input still goes through the destination use case's catalogue validation. */
public final class CourseSelection {
    private static final int LIMIT = 8;
    private final CourseSearchCatalog catalog;
    private final Map<String, List<CourseData>> cache = new LinkedHashMap<>(64, 0.75f, true);

    public CourseSelection(CourseSearchCatalog catalog) {
        this.catalog = catalog;
    }

    public List<CourseData> suggestions(String input) throws DataAccessException {
        SearchRequest request = new SearchRequest(input, "", 0);
        String query = request.getQuery();
        if (request.searchText().isEmpty() || query.length() > 200) {
            return List.of();
        }
        synchronized (cache) {
            if (cache.containsKey(query)) {
                return cache.get(query);
            }
        }
        List<CourseData> rows;
        if (request.isTitleOnly() || SearchCourses.looksLikeCode(query)) {
            // A complete code may have an exact hit after other prefix matches on a later page.
            int prefixLimit = query.matches("[a-z]{2,5}[0-9]{3}[a-z][0-9]?") ? Integer.MAX_VALUE : LIMIT;
            rows = SearchCourses.matchingCourses(catalog, request, prefixLimit).stream()
                    .limit(LIMIT).collect(Collectors.toUnmodifiableList());
        } else {
            rows = catalog.search(query, 1, LIMIT).courses.stream().map(CourseData::new)
                    .collect(Collectors.toUnmodifiableList());
        }
        synchronized (cache) {
            cache.put(query, rows);
            if (cache.size() > 64) {
                cache.remove(cache.keySet().iterator().next());
            }
        }
        return rows;
    }

    public String resolve(String input) throws DataAccessException {
        String code = new SearchRequest(input, "", 0).getQuery().toUpperCase(Locale.ROOT);
        if (code.matches("[A-Z]{2,5}[0-9]{3}[A-Z][0-9]?")) {
            return code;
        }
        List<CourseData> rows = suggestions(code);
        if (code.matches("[A-Z]{2,5}[0-9]{3}")) {
            List<String> matches = rows.stream().map(CourseData::getCode).filter(value -> value.startsWith(code))
                    .collect(Collectors.toList());
            if (matches.size() == 1) {
                return matches.get(0);
            }
            if (matches.size() > 1) {
                throw new DataAccessException("Choose a course: " + String.join(", ", matches) + ".");
            }
            if (rows.isEmpty()) {
                rows = suggestions(code.substring(0, code.length() - 1));
            }
        }
        if (rows.isEmpty()) {
            throw new DataAccessException("No matching course. Try a shorter code, course title, or full course code.");
        }
        throw new DataAccessException("Choose a suggestion, such as " + rows.get(0).getCode() + " — " + rows.get(0).getName() + ".");
    }
}
