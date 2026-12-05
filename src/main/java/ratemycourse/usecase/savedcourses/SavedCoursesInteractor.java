package ratemycourse.usecase.savedcourses;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import ratemycourse.entity.Course;
import ratemycourse.entity.SavedCourseList;
import ratemycourse.usecase.gateway.CourseCatalog;
import ratemycourse.usecase.gateway.DataAccessException;
import ratemycourse.usecase.gateway.SavedCourseRepository;
import ratemycourse.usecase.savedcourses.SavedCourseItemData.MetadataStatus;
import ratemycourse.usecase.savedcourses.SavedCoursesFailure.Operation;
import ratemycourse.usecase.savedcourses.SavedCoursesFailure.Reason;

/**
 * Interactor implementing the shared UC4 input boundary for saving, loading, and removing course references.
 * Coordinates domain validation, repository operations, and optional current metadata; it does not own storage details.
 * {@link SavedCourseList} supplies identity and membership rules. The injected repository confirms storage operations,
 * the catalog checks new courses and supplies load metadata, and the output boundary receives plain result values.
 *
 * <p>These interfaces keep concrete DAOs and presentation code outside the use-case layer.
 * Expected validation and data-access failures become output outcomes. This class does not synchronize requests;
 * atomic membership mutations are the repository's responsibility, not the preliminary save lookup's.
 */
public final class SavedCoursesInteractor implements SavedCoursesInputBoundary {
    private final SavedCourseRepository repository;
    private final CourseCatalog catalog;
    private final SavedCoursesOutputBoundary output;

    /**
     * Receives the collaborators needed to run UC4 without constructing a DAO, HTTP client, or presenter.
     * Does not access storage or the catalog during construction.
     *
     * @param repository storage boundary for detached loads and confirmed membership mutations
     * @param catalog shared course lookup boundary, used for new saves and optional load metadata
     * @param output recipient of one success or failure outcome per handled request
     * @throws NullPointerException if any collaborator is null
     */
    public SavedCoursesInteractor(SavedCourseRepository repository, CourseCatalog catalog, SavedCoursesOutputBoundary output) {
        this.repository = Objects.requireNonNull(repository);
        this.catalog = Objects.requireNonNull(catalog);
        this.output = Objects.requireNonNull(output);
    }

    /**
     * Validates a save request and reads confirmed membership before doing any catalog lookup.
     * A duplicate produces added=false without a lookup or mutation. A new reference requires a matching catalog course
     * before the repository is asked to add it. Uses the repository's actual result in case membership changed meanwhile.
     * Publishes success only after confirmation; invalid input, unknown courses, and catalog/storage failures produce failure output.
     *
     * @param input raw profile ID and full course code to save; null is handled as invalid input
     */
    @Override
    public void save(SaveCourseInputData input) {
        Identity identity = validate(Operation.SAVE, input == null ? null : input.getProfileId(),
                input == null ? null : input.getCourseCode());
        if (identity == null) {
            return;
        }
        String profile = identity.profileId;
        String code = identity.courseCode;
        SavedCourseList saved;
        try {
            saved = repository.load(profile);
        } catch (DataAccessException ex) {
            fail(Operation.SAVE, Reason.STORAGE_FAILURE, profile, code);
            return;
        }
        if (saved.contains(code)) {
            output.presentSave(new SaveCourseOutputData(profile, code, false));
            return;
        }
        try {
            Optional<Course> course = catalog.findByCode(code);
            if (course.isEmpty()) {
                fail(Operation.SAVE, Reason.UNKNOWN_COURSE, profile, code);
                return;
            }
            if (!matches(code, course.get())) {
                fail(Operation.SAVE, Reason.CATALOG_FAILURE, profile, code);
                return;
            }
        } catch (DataAccessException ex) {
            fail(Operation.SAVE, Reason.CATALOG_FAILURE, profile, code);
            return;
        }
        boolean added;
        try {
            added = repository.addIfAbsent(profile, code);
        } catch (DataAccessException ex) {
            fail(Operation.SAVE, Reason.STORAGE_FAILURE, profile, code);
            return;
        }
        output.presentSave(new SaveCourseOutputData(profile, code, added));
    }

    /**
     * Loads a profile's ordered references and retrieves optional current metadata for each one.
     * Never writes or removes references. Empty membership is success without catalog calls; missing or failed metadata
     * is represented per item. Invalid input or a storage read failure produces one overall failure outcome.
     *
     * @param input raw profile ID whose references are requested; null is handled as invalid input
     */
    @Override
    public void load(LoadSavedCoursesInputData input) {
        Identity identity = validate(Operation.LOAD, input == null ? null : input.getProfileId(), null);
        if (identity == null) {
            return;
        }
        String profile = identity.profileId;
        SavedCourseList saved;
        try {
            saved = repository.load(profile);
        } catch (DataAccessException ex) {
            fail(Operation.LOAD, Reason.STORAGE_FAILURE, profile, null);
            return;
        }
        List<SavedCourseItemData> items = new ArrayList<>();
        for (String code : saved.getCourseCodes()) {
            items.add(metadata(code));
        }
        output.presentLoad(new LoadSavedCoursesOutputData(profile, items));
    }

    /**
     * Validates a removal and asks the repository to remove it if present, without consulting the catalog.
     * This allows removal even when metadata is offline or the course is no longer listed.
     * Publishes the confirmed removed flag, or a failure outcome for invalid input or a repository failure.
     *
     * @param input raw profile ID and full course code to remove; null is handled as invalid input
     */
    @Override
    public void remove(RemoveCourseInputData input) {
        Identity identity = validate(Operation.REMOVE, input == null ? null : input.getProfileId(),
                input == null ? null : input.getCourseCode());
        if (identity == null) {
            return;
        }
        String profile = identity.profileId;
        String code = identity.courseCode;
        boolean removed;
        try {
            removed = repository.removeIfPresent(profile, code);
        } catch (DataAccessException ex) {
            fail(Operation.REMOVE, Reason.STORAGE_FAILURE, profile, code);
            return;
        }
        output.presentRemove(new RemoveCourseOutputData(profile, code, removed));
    }

    /**
     * Converts a metadata lookup into a plain output item without discarding the saved reference.
     * An authoritative absence becomes NOT_FOUND; lookup failure, mismatched identity, or a missing/blank title becomes UNAVAILABLE.
     *
     * @param code canonical saved reference to look up
     * @return an item retaining the reference, with a title only when matching, usable metadata is available
     */
    private SavedCourseItemData metadata(String code) {
        MetadataStatus status = MetadataStatus.UNAVAILABLE;
        try {
            Optional<Course> result = catalog.findByCode(code);
            if (result.isEmpty()) {
                status = MetadataStatus.NOT_FOUND;
            } else {
                Course course = result.get();
                if (matches(code, course) && course.title != null && !course.title.isBlank()) {
                    return new SavedCourseItemData(code, Optional.of(course.title), MetadataStatus.AVAILABLE,
                            course.faculty == null ? "" : course.faculty, course.credits, course.calendarLinks);
                }
            }
        } catch (DataAccessException ex) {
            // A metadata outage never removes the saved reference or fails the whole load.
        }
        return new SavedCourseItemData(code, Optional.empty(), status);
    }

    /**
     * Checks that returned metadata identifies the requested reference after domain normalization.
     * Prevents another course's metadata from authorizing a save or supplying a loaded title.
     *
     * @param code canonical requested code
     * @param course nonnull metadata returned by the catalog
     * @return true for a matching valid identity; false for an invalid or different returned code
     */
    private static boolean matches(String code, Course course) {
        try {
            return code.equals(SavedCourseList.normalizeCourseCode(course.code));
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    /**
     * Applies the entity's identity rules before any storage or catalog access.
     * Validates fields independently so a failure can retain a valid profile even if the code is invalid, or vice versa.
     * Publishes INVALID_INPUT itself when validation fails; the caller must then stop without publishing another outcome.
     *
     * @param operation requested operation; LOAD needs no course code
     * @param rawProfile unvalidated profile ID, possibly null
     * @param rawCode unvalidated course code, possibly null or unused for LOAD
     * @return normalized identity on success; null after publishing a validation failure
     */
    private Identity validate(Operation operation, String rawProfile, String rawCode) {
        String profile = null;
        String code = null;
        try {
            profile = SavedCourseList.normalizeProfileId(rawProfile);
        } catch (IllegalArgumentException ex) {
            // Invalid identity is represented by null in the failure output.
        }
        if (operation != Operation.LOAD) {
            try {
                code = SavedCourseList.normalizeCourseCode(rawCode);
            } catch (IllegalArgumentException ex) {
                // Invalid identity is represented by null in the failure output.
            }
        }
        if (profile == null || (operation != Operation.LOAD && code == null)) {
            fail(operation, Reason.INVALID_INPUT, profile, code);
            return null;
        }
        return new Identity(profile, code);
    }

    /**
     * Sends a structured failure without exposing an infrastructure exception or choosing UI wording.
     *
     * @param operation operation that could not complete
     * @param reason use-case failure category
     * @param profile normalized valid profile ID, or null when unavailable
     * @param code canonical valid course code, or null when unavailable or unused
     */
    private void fail(Operation operation, Reason reason, String profile, String code) {
        output.presentFailure(new SavedCoursesFailure(operation, reason, profile, code));
    }

    /** Private data holder keeping validated request identity inside the interactor. */
    private static final class Identity {
        private final String profileId;
        private final String courseCode;

        /**
         * @param profileId validated, trimmed profile ID
         * @param courseCode canonical course code, or null for a load request
         */
        private Identity(String profileId, String courseCode) {
            this.profileId = profileId;
            this.courseCode = courseCode;
        }
    }
}
