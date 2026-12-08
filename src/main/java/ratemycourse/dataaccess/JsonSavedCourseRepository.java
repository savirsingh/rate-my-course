package ratemycourse.dataaccess;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.Strictness;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import ratemycourse.entity.SavedCourseList;
import ratemycourse.usecase.gateway.DataAccessException;
import ratemycourse.usecase.gateway.ProfileNameSource;
import ratemycourse.usecase.gateway.SavedCourseRepository;

/**
 * Concrete DAO implementing the use-case repository interface with a schema-version-1 UTF-8 JSON file.
 * Owns file access, JSON validation, and safe replacement, while {@link SavedCourseList} owns membership rules.
 * Gson handles JSON syntax; JDK file APIs provide reading, temporary sibling files, and atomic replacement.
 * These infrastructure dependencies stay in this outer layer rather than entering the interactor or entity.
 *
 * <p>The caller supplies the path, whose parent directory must already exist for writes.
 * Each operation rereads detached state; there is no cache. A missing file is empty storage, but invalid or unreadable
 * data is a failure rather than permission to reset it. Profile IDs are JSON keys, never parts of a generated path.
 *
 * <p>Complete operations synchronize on this instance only; separate instances, processes, and sync services
 * are outside this guarantee. Writes close a temporary sibling before atomic replacement, so readers do not see
 * a partially written document. Unsupported atomic moves fail without a weaker fallback. Atomic visibility on a
 * supporting filesystem does not guarantee survival of a crash or power loss because no fsync is performed.
 */
public final class JsonSavedCourseRepository implements SavedCourseRepository, ProfileNameSource {
    private static final Gson JSON = new GsonBuilder().setStrictness(Strictness.STRICT).setPrettyPrinting().create();
    private final Path path;
    private final AtomicReplacement replacement;

    /**
     * Selects an explicit storage location and the production atomic-replacement operation.
     * Does not create or read the file, create directories, or choose a hidden default location.
     *
     * @param path caller-selected JSON file path; relative paths are resolved to an absolute normalized path
     * @throws NullPointerException if the path is null
     * @throws SecurityException if access rules prevent resolving the absolute path
     */
    public JsonSavedCourseRepository(Path path) {
        this(path, (source, target) -> Files.move(source, target,
                StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING));
    }

    /**
     * Supplies the replacement step separately so package-local tests can force a failure without file permissions or sleeps.
     * Production construction uses the atomic move above; this helper does not broaden the use-case repository interface.
     *
     * @param path caller-selected JSON file path, resolved to an absolute normalized path
     * @param replacement operation that must atomically move a completed temporary file to the target or report failure
     * @throws NullPointerException if either argument is null
     * @throws SecurityException if access rules prevent resolving the absolute path
     */
    JsonSavedCourseRepository(Path path, AtomicReplacement replacement) {
        this.path = Objects.requireNonNull(path).toAbsolutePath().normalize();
        this.replacement = Objects.requireNonNull(replacement);
    }

    /** Internal concrete-DAO collaborator isolating atomic replacement for deterministic persistence tests. */
    @FunctionalInterface
    interface AtomicReplacement {
        /**
         * Replaces the target with the completed temporary file; success consumes the source path.
         *
         * @param source closed temporary sibling file containing the complete candidate document
         * @param target repository's selected storage path
         * @throws IOException if replacement fails, including when atomic moves are unsupported
         */
        void replace(Path source, Path target) throws IOException;
    }

    @Override
    public synchronized Set<String> profileNames() throws DataAccessException {
        return Set.copyOf(readProfiles().keySet());
    }

    /**
     * Reads and validates the whole document, then returns detached membership for exactly one profile.
     * Does not create or modify a file, including when the file or profile is missing.
     *
     * @param profileId nonblank demo-profile ID; surrounding whitespace is removed and case is preserved
     * @return detached saved references in order, or an empty entity for missing storage/profile
     * @throws IllegalArgumentException if the profile ID is null or blank
     * @throws DataAccessException if the file cannot be read or any stored structure/reference is invalid
     */
    @Override
    public synchronized SavedCourseList load(String profileId) throws DataAccessException {
        String profile = SavedCourseList.normalizeProfileId(profileId);
        SavedCourseList saved = readProfiles().get(profile);
        return saved == null ? new SavedCourseList(profile) : saved;
    }

    /**
     * Adds a normalized reference and atomically replaces the file only if membership changes.
     * Preserves all other profiles and performs no catalog lookup. A duplicate returns without writing a file.
     * The whole read/change/write sequence runs under this instance's monitor.
     *
     * @param profileId nonblank demo-profile ID that owns the reference
     * @param courseCode complete course code to normalize and save; format does not prove catalog existence
     * @return true after a changed document is persisted; false for a confirmed duplicate
     * @throws IllegalArgumentException if the profile ID or course-code format is invalid
     * @throws DataAccessException if reading, validation, writing, or atomic replacement fails
     */
    @Override
    public synchronized boolean addIfAbsent(String profileId, String courseCode) throws DataAccessException {
        return mutate(profileId, courseCode, true);
    }

    /**
     * Removes a normalized reference and atomically replaces the file only if membership changes.
     * Leaves other references/profiles intact and requires no catalog access. An absent reference causes no write.
     * The whole read/change/write sequence runs under this instance's monitor.
     *
     * @param profileId nonblank demo-profile ID that owns the reference
     * @param courseCode complete course code to normalize and remove
     * @return true after removal is persisted; false for a confirmed absent-reference no-op
     * @throws IllegalArgumentException if the profile ID or course-code format is invalid
     * @throws DataAccessException if reading, validation, writing, or atomic replacement fails
     */
    @Override
    public synchronized boolean removeIfPresent(String profileId, String courseCode) throws DataAccessException {
        return mutate(profileId, courseCode, false);
    }

    /**
     * Shares the read/change/write process used by the synchronized mutation methods; callers hold this instance's monitor.
     * Changes only detached candidate state and persists only a membership change, so no failed write changes a cached entity.
     *
     * @param profileId profile ID to normalize before reading storage
     * @param courseCode full code to normalize before reading storage
     * @param adding true to add an absent reference; false to remove a present one
     * @return true after persisting a change; false if the confirmed membership already satisfies the request
     * @throws IllegalArgumentException if request identity is invalid
     * @throws DataAccessException if storage validation, reading, or persistence fails
     */
    private boolean mutate(String profileId, String courseCode, boolean adding) throws DataAccessException {
        String profile = SavedCourseList.normalizeProfileId(profileId);
        String code = SavedCourseList.normalizeCourseCode(courseCode);
        Map<String, SavedCourseList> candidates = readProfiles();
        SavedCourseList candidate = candidates.getOrDefault(profile, new SavedCourseList(profile));
        boolean changed = adding ? candidate.add(code) : candidate.remove(code);
        if (changed) {
            candidates.put(profile, candidate);
            persist(candidates);
        }
        return changed;
    }

    /**
     * Reads fresh candidate state and validates the complete schema before exposing any profile.
     * Requires one schemaVersion of 1 and one profiles object, with no unknown/duplicate root fields or trailing content.
     * Only a missing file means empty storage; a failed read or malformed document must stop a later write.
     *
     * @return detached, ordered profile map, empty when the selected file is missing
     * @throws DataAccessException if reading or strict JSON/schema validation fails
     */
    private Map<String, SavedCourseList> readProfiles() throws DataAccessException {
        Reader source;
        try {
            source = Files.newBufferedReader(path, StandardCharsets.UTF_8);
        } catch (NoSuchFileException ex) {
            return new LinkedHashMap<>();
        } catch (IOException | SecurityException ex) {
            throw new DataAccessException("Saved courses could not be read.", ex);
        }
        try (JsonReader reader = new JsonReader(source)) {
            reader.setStrictness(Strictness.STRICT);
            reader.beginObject();
            boolean versionSeen = false;
            Map<String, SavedCourseList> profiles = null;
            while (reader.hasNext()) {
                String name = reader.nextName();
                if ("schemaVersion".equals(name) && !versionSeen) {
                    require(reader.peek() == JsonToken.NUMBER && "1".equals(reader.nextString()));
                    versionSeen = true;
                } else if ("profiles".equals(name) && profiles == null) {
                    profiles = readProfileEntries(reader);
                } else {
                    throw new IllegalArgumentException("Unexpected or duplicate schema field.");
                }
            }
            reader.endObject();
            require(versionSeen && profiles != null && reader.peek() == JsonToken.END_DOCUMENT);
            return profiles;
        } catch (IOException | IllegalArgumentException | IllegalStateException | SecurityException ex) {
            throw new DataAccessException("Saved courses storage is unreadable or invalid.", ex);
        }
    }

    /**
     * Validates every stored profile and reference while building detached entities.
     * Requires IDs/codes already in canonical form and rejects duplicate profile keys or course references;
     * silently normalizing or deduplicating a damaged file could hide data loss before a later replacement.
     *
     * @param reader strict JSON reader positioned at the profiles object
     * @return profiles in file order, each containing valid references in saved order
     * @throws IOException if reading fails or JSON syntax is malformed
     * @throws IllegalStateException if a JSON value has the wrong structural type
     * @throws IllegalArgumentException if an identity, reference, or duplicate violates the storage schema
     */
    private static Map<String, SavedCourseList> readProfileEntries(JsonReader reader) throws IOException {
        Map<String, SavedCourseList> profiles = new LinkedHashMap<>();
        reader.beginObject();
        while (reader.hasNext()) {
            String profile = reader.nextName();
            require(profile.equals(SavedCourseList.normalizeProfileId(profile)) && !profiles.containsKey(profile));
            SavedCourseList saved = new SavedCourseList(profile);
            reader.beginArray();
            while (reader.hasNext()) {
                require(reader.peek() == JsonToken.STRING);
                String code = reader.nextString();
                require(code.equals(SavedCourseList.normalizeCourseCode(code)) && saved.add(code));
            }
            reader.endArray();
            profiles.put(profile, saved);
        }
        reader.endObject();
        return profiles;
    }

    /**
     * Rejects a schema violation so the surrounding read operation can report a storage failure.
     *
     * @param valid whether a required schema or canonical-reference rule holds
     * @throws IllegalArgumentException if the required rule does not hold
     */
    private static void require(boolean valid) {
        if (!valid) {
            throw new IllegalArgumentException("Invalid saved courses schema or reference.");
        }
    }

    /**
     * Serializes all candidate profiles to a temporary sibling, closes it, then atomically replaces the selected file.
     * Keeping the incomplete write separate protects the existing document until the replacement step.
     * No directories are created and unsupported atomic replacement is reported without falling back to an ordinary move.
     * On failure, attempts to delete the temporary file; cleanup failures are reported or attached to the original failure.
     *
     * @param profiles complete validated candidate state, including profiles unaffected by the mutation
     * @throws DataAccessException if writing, atomic replacement, or temporary-file cleanup fails
     */
    private void persist(Map<String, SavedCourseList> profiles) throws DataAccessException {
        JsonObject document = new JsonObject();
        document.addProperty("schemaVersion", 1);
        JsonObject entries = new JsonObject();
        for (Map.Entry<String, SavedCourseList> entry : profiles.entrySet()) {
            JsonArray codes = new JsonArray();
            entry.getValue().getCourseCodes().forEach(codes::add);
            entries.add(entry.getKey(), codes);
        }
        document.add("profiles", entries);
        Path temporary = null;
        DataAccessException failure = null;
        try {
            temporary = Files.createTempFile(path.getParent(), ".saved-courses-", ".tmp");
            try (Writer writer = Files.newBufferedWriter(temporary, StandardCharsets.UTF_8)) {
                JSON.toJson(document, writer);
            }
            replacement.replace(temporary, path);
            temporary = null;
        } catch (IOException | SecurityException | com.google.gson.JsonIOException ex) {
            failure = new DataAccessException("Saved courses could not be persisted by atomic replacement.", ex);
            throw failure;
        } finally {
            if (temporary != null) {
                try {
                    Files.deleteIfExists(temporary);
                } catch (IOException | SecurityException ex) {
                    if (failure != null) {
                        failure.addSuppressed(ex);
                    } else {
                        throw new DataAccessException("Saved courses temporary file could not be cleaned up.", ex);
                    }
                }
            }
        }
    }
}
