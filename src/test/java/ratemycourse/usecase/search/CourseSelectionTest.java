package ratemycourse.usecase.search;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import ratemycourse.dataaccess.TsvCourseCatalogue;
import ratemycourse.entity.Course;
import ratemycourse.usecase.gateway.CourseSearchPage;
import ratemycourse.usecase.gateway.DataAccessException;

import static org.junit.jupiter.api.Assertions.*;

class CourseSelectionTest {
    private final CourseSelection selection = new CourseSelection(TsvCourseCatalogue.bundledDemo());

    @Test
    void canonicalAndAbbreviatedInputsResolveToTheSameCourseRegardlessOfCase() throws Exception {
        assertEquals("CSC207H1", selection.resolve("  CsC207h1 "));
        assertEquals("CSC207H1", selection.resolve("csc 207"));
        assertEquals("MAT137Y1", selection.resolve("mat137"));
    }

    @Test
    void partialCodesAndTitlesSuggestCanonicalCodesAndNames() throws Exception {
        assertEquals("Software Design", selection.suggestions("csc20").get(0).getName());
        assertEquals("CSC207H1", selection.suggestions("software").get(0).getCode());
        assertThrows(DataAccessException.class, () -> selection.resolve("software"));
    }

    @Test
    void evenAnAmbiguousMatchOnALaterPageRequiresExplicitChoice() throws Exception {
        List<Course> courses = new ArrayList<>();
        for (int i = 100; i < 200; i++) {
            courses.add(course("AAA" + i + "H1", "CSC207 preparation"));
        }
        courses.add(course("CSC207H1", "Design"));
        courses.add(course("CSC207Y1", "Design, full year"));
        AtomicInteger reads = new AtomicInteger();
        CourseSelection picker = new CourseSelection((q, page, size) -> {
            reads.incrementAndGet();
            int start = (page - 1) * size;
            return new CourseSearchPage(courses.subList(start, Math.min(start + size, courses.size())), courses.size(), page, size);
        });
        List<CourseData> rows = picker.suggestions("csc207");
        assertEquals(8, rows.size());
        assertEquals("CSC207H1", rows.get(0).getCode());
        assertEquals("CSC207Y1", rows.get(1).getCode());
        String error = assertThrows(DataAccessException.class, () -> picker.resolve("CSC207")).getMessage();
        assertTrue(error.contains("CSC207H1") && error.contains("CSC207Y1"));
        assertEquals(2, reads.get());
    }

    @Test
    void partialSuggestionsFindCodePrefixesPastIncidentalTitlesAndStopWhenThePopupIsFull() throws Exception {
        List<Course> courses = new ArrayList<>();
        for (int i = 100; i < 200; i++) {
            courses.add(course("AAA" + i + "H1", "Mathematics"));
            courses.add(course("MAT" + i + "H1", "Algebra"));
            courses.add(course("ZZZ" + i + "H1", "Mathematical applications"));
        }
        courses.sort(Comparator.comparing(course -> course.code));
        AtomicInteger pages = new AtomicInteger();
        CourseSelection picker = new CourseSelection((query, page, size) -> {
            pages.incrementAndGet();
            int start = (page - 1) * size;
            return new CourseSearchPage(courses.subList(start, start + size), courses.size(), page, size);
        });
        List<CourseData> rows = picker.suggestions("mat");
        assertEquals(8, rows.size());
        assertTrue(rows.stream().allMatch(row -> row.getCode().startsWith("MAT")));
        assertEquals(2, pages.get());
    }

    @Test
    void missingCodeOffersAShorterSearchAndCatalogueFailuresCanBeRetried() {
        assertTrue(assertThrows(DataAccessException.class, () -> selection.resolve("ZZZ999")).getMessage().contains("shorter"));
        AtomicInteger calls = new AtomicInteger();
        CourseSelection retry = new CourseSelection((q, page, size) -> {
            if (calls.incrementAndGet() == 1) {
                throw new DataAccessException("Offline");
            }
            return new CourseSearchPage(List.of(course("CSC207H1", "Design")), 1, page, size);
        });
        assertEquals("Offline", assertThrows(DataAccessException.class, () -> retry.resolve("CSC207")).getMessage());
        assertEquals("CSC207H1", assertDoesNotThrow(() -> retry.resolve("csc207")));
    }

    @Test
    void codeRankingPrecedesPaginationAndPreservesTheOptionalSubjectFilter() {
        List<Course> matches = List.of(course("CSC310H1", "Information Theory"), course("MAT223H1", "Linear Algebra"));
        AtomicReference<SearchResponse> output = new AtomicReference<>();
        SearchCourses search = new SearchCourses((q, page, size) -> new CourseSearchPage(matches, 2, page, size), output::set);
        search.execute(new SearchRequest("mat", "", 0, 1, 1));
        assertEquals("MAT223H1", output.get().getCourses().get(0).getCode());
        search.execute(new SearchRequest("mat", "", 0, 2, 1));
        assertEquals(1, output.get().getTotal());
        assertTrue(output.get().getCourses().isEmpty());
        search.execute(new SearchRequest("mat", "CSC", 0));
        assertEquals(0, output.get().getTotal());
        search.execute(new SearchRequest("TITLE: Mat", "CSC", 3));
        assertEquals(1, output.get().getTotal());
        assertEquals("CSC310H1", output.get().getCourses().get(0).getCode());
    }

    @Test
    void recognizesDepartmentsFromLaterPagesEvenWhenTheOptionalFilterExcludesThem() {
        List<Course> first = new ArrayList<>();
        for (int i = 100; i < 200; i++) {
            first.add(course("AAA" + i + "H1", "QZX2 materials"));
        }
        AtomicInteger reads = new AtomicInteger();
        AtomicReference<SearchResponse> output = new AtomicReference<>();
        SearchCourses search = new SearchCourses((query, page, size) -> {
            assertTrue(List.of("qzx", "qzx2", "materials").contains(query));
            reads.incrementAndGet();
            return new CourseSearchPage(page == 1 ? first : List.of(course("QZX201H1", "Materials")), 101, page, size);
        }, output::set);
        for (String query : List.of("QZX", "qzx2")) {
            search.execute(new SearchRequest(query, "", 0, 1, 1));
            assertEquals(1, output.get().getTotal());
            assertEquals("QZX201H1", output.get().getCourses().get(0).getCode());
            int initialReads = reads.get();
            search.execute(new SearchRequest(query, "", 0, 2, 1));
            assertTrue(output.get().getCourses().isEmpty());
            assertEquals(initialReads, reads.get());
        }
        search.execute(new SearchRequest("qzx", "AAA", 0));
        assertEquals(0, output.get().getTotal());
        search.execute(new SearchRequest("Title:QZX", "AAA", 1));
        assertEquals(100, output.get().getTotal());
        search.execute(new SearchRequest("materials", "QZX", 2));
        assertEquals(1, output.get().getTotal());
    }

    private static Course course(String code, String title) {
        return new Course(code, title, "", null, List.of());
    }
}
