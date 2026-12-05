package ratemycourse.usecase.savedcourses;

import java.util.Objects;
import java.util.Optional;
import java.math.BigDecimal;
import java.util.List;

/**
 * Immutable output data object for one saved reference and its optional current title.
 * Keeps the reference visible even if catalog metadata is missing or temporarily unusable.
 * Depends on plain strings, an optional title, and a status enum rather than the catalog's Course entity,
 * so the output boundary remains independent of API and storage details.
 */
public final class SavedCourseItemData {
    /**
     * Output values describing metadata: AVAILABLE has a usable title; NOT_FOUND means the catalog
     * authoritatively reported no course; UNAVAILABLE means lookup failed or returned unusable metadata.
     */
    public enum MetadataStatus { AVAILABLE, NOT_FOUND, UNAVAILABLE }

    public final String courseCode;
    public final Optional<String> title;
    public final MetadataStatus metadataStatus;
    public final String faculty;
    public final Optional<BigDecimal> credits;
    public final List<String> calendarLinks;

    /**
     * Packages an item and checks that its title agrees with its metadata status.
     * Does not normalize the reference or check whether the course exists; the interactor supplies those values.
     *
     * @param courseCode nonnull canonical saved reference, retained regardless of metadata availability
     * @param title nonblank title for AVAILABLE; an empty optional for either other status
     * @param metadataStatus result of the interactor's metadata lookup for this reference
     * @throws NullPointerException if any argument is null
     * @throws IllegalArgumentException if AVAILABLE lacks a nonblank title or another status includes a title
     */
    public SavedCourseItemData(String courseCode, Optional<String> title, MetadataStatus metadataStatus) {
        this(courseCode, title, metadataStatus, "", Optional.empty(), List.of());
    }

    /** Carries available official metadata as plain output values without exposing the Course entity. */
    public SavedCourseItemData(String courseCode, Optional<String> title, MetadataStatus metadataStatus,
            String faculty, Optional<BigDecimal> credits, List<String> calendarLinks) {
        this.courseCode = Objects.requireNonNull(courseCode);
        this.title = Objects.requireNonNull(title);
        this.metadataStatus = Objects.requireNonNull(metadataStatus);
        this.faculty = Objects.requireNonNull(faculty);
        this.credits = Objects.requireNonNull(credits);
        this.calendarLinks = List.copyOf(calendarLinks);
        if (metadataStatus == MetadataStatus.AVAILABLE ? title.isEmpty() || title.get().isBlank() : title.isPresent()) {
            throw new IllegalArgumentException("Only available metadata has a nonblank title.");
        }
    }
}
