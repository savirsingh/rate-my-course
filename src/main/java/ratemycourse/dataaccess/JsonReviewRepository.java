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
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import ratemycourse.entity.Review;
import ratemycourse.entity.ReviewDetails;
import ratemycourse.usecase.gateway.ProfileNameSource;
import ratemycourse.usecase.gateway.ReviewDetailsRepository;
import ratemycourse.usecase.gateway.DataAccessException;
import ratemycourse.usecase.gateway.ReviewRepository;
import ratemycourse.usecase.gateway.ReviewSubmissionRepository;
import ratemycourse.usecase.submitreview.SubmitReviewInputData;

/** Stores full UC2 submissions and projects their ratings for UC3. Each operation reads fresh data. */
public final class JsonReviewRepository implements ReviewRepository, ReviewSubmissionRepository,
        ReviewDetailsRepository, ProfileNameSource {
    private static final Gson JSON = new GsonBuilder().setStrictness(Strictness.STRICT).setPrettyPrinting().create();
    private static final Pattern COURSE_CODE = Pattern.compile("[a-zA-Z]{2,5}[0-9]{3}[a-zA-Z][0-9]?");
    private static final Map<String, JsonToken> FIELDS = Map.of("courseCode", JsonToken.STRING, "term", JsonToken.STRING,
            "enjoyment", JsonToken.NUMBER, "difficulty", JsonToken.NUMBER, "workload", JsonToken.NUMBER,
            "comment", JsonToken.STRING, "profileId", JsonToken.STRING);
    // File locks serialize separate application processes. A JVM must also serialize its own overlapping lock requests.
    private static final Object WRITERS = new Object();
    private final Path path;

    public JsonReviewRepository(Path path) {
        this.path = path.toAbsolutePath().normalize();
    }

    @Override
    public Set<String> profileNames() throws DataAccessException {
        return readReviews(storagePath()).reviews.stream().map(row -> row.profileId)
                .filter(Objects::nonNull).collect(Collectors.toUnmodifiableSet());
    }

    @Override
    public List<Review> findByCourseCode(String code) throws DataAccessException {
        return detailsFor(code).stream().map(row -> row.ratings).collect(Collectors.toUnmodifiableList());
    }

    @Override
    public List<ReviewDetails> detailsFor(String code) throws DataAccessException {
        if (code == null || code.isBlank()) {
            throw new DataAccessException("A course code is required.");
        }
        String normalized = code.strip().toUpperCase(Locale.ROOT);
        List<ReviewDetails> matches = new ArrayList<>();
        for (SubmitReviewInputData stored : readReviews(storagePath()).reviews) {
            if (stored.courseCode.equals(normalized)) {
                matches.add(new ReviewDetails(new Review(stored.enjoyment, stored.difficulty, stored.workload),
                        stored.term, stored.comment, stored.profileId));
            }
        }
        return List.copyOf(matches);
    }

    @Override
    public ratemycourse.usecase.gateway.ReviewSubmissionRepository.SaveResult saveIfUnique(
            SubmitReviewInputData submission) throws DataAccessException {
        SubmitReviewInputData review = validated(submission);
        Path target = storagePath();
        if (target.getParent() == null) {
            throw new DataAccessException("Review storage must be a file.");
        }
        synchronized (WRITERS) {
            try {
                Files.createDirectories(target.getParent());
                Path lock = target.resolveSibling(target.getFileName() + ".lock");
                try (FileChannel channel = FileChannel.open(lock, StandardOpenOption.CREATE, StandardOpenOption.WRITE);
                        FileLock held = channel.lock()) {
                    ReadResult read = readReviews(target);
                    List<SubmitReviewInputData> reviews = read.reviews;
                    if (hasDuplicate(reviews, review)) {
                        return ratemycourse.usecase.gateway.ReviewSubmissionRepository.SaveResult.DUPLICATE;
                    }
                    reviews.add(review);
                    replaceFile(target, reviews);
                    return ratemycourse.usecase.gateway.ReviewSubmissionRepository.SaveResult.SAVED;
                }
            } catch (IOException | SecurityException ex) {
                throw new DataAccessException("Review storage could not be written.", ex);
            }
        }
    }

    private Path storagePath() throws DataAccessException {
        try {
            // Replace the destination of a configured file link, preserving the link itself across saves.
            return Files.isSymbolicLink(path) ? path.toRealPath() : path;
        } catch (IOException | SecurityException ex) {
            throw new DataAccessException("The review storage path is inaccessible.", ex);
        }
    }

    private static ReadResult readReviews(Path path) throws DataAccessException {
        Reader source;
        try {
            source = Files.newBufferedReader(path);
        } catch (NoSuchFileException ex) {
            return new ReadResult(new ArrayList<>());
        } catch (IOException | SecurityException ex) {
            throw new DataAccessException("Review storage could not be read.", ex);
        }
        try (JsonReader reader = new JsonReader(source)) {
            reader.setStrictness(Strictness.STRICT);
            reader.beginObject();
            boolean versionSeen = false;
            int version = 0;
            boolean reviewsSeen = false;
            List<Map<String, String>> rows = null;
            while (reader.hasNext()) {
                String name = reader.nextName();
                if ("schemaVersion".equals(name) && !versionSeen) {
                    require(reader.peek() == JsonToken.NUMBER);
                    version = Integer.parseInt(reader.nextString());
                    require(version == 1 || version == 2);
                    versionSeen = true;
                } else if ("reviews".equals(name) && !reviewsSeen) {
                    require(reader.peek() == JsonToken.BEGIN_ARRAY);
                    reviewsSeen = true;
                    rows = new ArrayList<>();
                    reader.beginArray();
                    while (reader.hasNext()) {
                        rows.add(readReviewFields(reader));
                    }
                    reader.endArray();
                } else {
                    throw new DataAccessException("Unexpected or duplicate field in review storage.");
                }
            }
            reader.endObject();
            require(versionSeen && reviewsSeen && reader.peek() == JsonToken.END_DOCUMENT);
            List<SubmitReviewInputData> reviews = new ArrayList<>();
            for (Map<String, String> fields : rows) {
                reviews.add(readReview(fields, version));
            }
            return new ReadResult(reviews);
        } catch (IOException | IllegalArgumentException | IllegalStateException | SecurityException ex) {
            throw new DataAccessException("Review storage is unreadable or invalid.", ex);
        }
    }

    private static Map<String, String> readReviewFields(JsonReader reader) throws IOException, DataAccessException {
        Map<String, String> fields = new HashMap<>();
        reader.beginObject();
        while (reader.hasNext()) {
            String name = reader.nextName();
            JsonToken expected = FIELDS.get(name);
            require(expected != null && reader.peek() == expected && !fields.containsKey(name));
            fields.put(name, reader.nextString());
        }
        reader.endObject();
        return fields;
    }

    private static SubmitReviewInputData readReview(Map<String, String> fields, int version) throws DataAccessException {
        require(version == 1 ? fields.size() == FIELDS.size() - 1 && !fields.containsKey("profileId")
                : fields.size() == FIELDS.size());
        String profileId = version == 1 || fields.get("profileId").isEmpty() ? null : fields.get("profileId");
        return validated(new SubmitReviewInputData(fields.get("courseCode"), fields.get("term"),
                Integer.parseInt(fields.get("enjoyment")), Integer.parseInt(fields.get("difficulty")),
                Integer.parseInt(fields.get("workload")), fields.get("comment"),
                profileId));
    }

    private static SubmitReviewInputData validated(SubmitReviewInputData review) throws DataAccessException {
        require(review != null && review.courseCode != null && COURSE_CODE.matcher(review.courseCode.strip()).matches());
        require(review.term != null && !review.term.isBlank() && review.term.length() <= 40);
        require(review.profileId == null || !review.profileId.isBlank());
        String comment = review.comment == null ? "" : review.comment;
        require(comment.length() <= 2000);
        try {
            new Review(review.enjoyment, review.difficulty, review.workload);
        } catch (IllegalArgumentException ex) {
            throw new DataAccessException("Review storage contains invalid ratings.", ex);
        }
        return new SubmitReviewInputData(review.courseCode.strip().toUpperCase(Locale.ROOT), normalizeTerm(review.term),
                review.enjoyment, review.difficulty, review.workload, comment,
                review.profileId == null ? null : review.profileId.strip());
    }

    private static boolean hasDuplicate(List<SubmitReviewInputData> reviews, SubmitReviewInputData candidate) {
        for (SubmitReviewInputData review : reviews) {
            if (candidate.profileId != null && candidate.profileId.equals(review.profileId)
                    && candidate.courseCode.equals(review.courseCode)
                    && normalizeTerm(candidate.term).equals(normalizeTerm(review.term))) {
                return true;
            }
        }
        return false;
    }

    private static String normalizeTerm(String term) {
        return term.strip().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    private static final class ReadResult {
        private final List<SubmitReviewInputData> reviews;

        private ReadResult(List<SubmitReviewInputData> reviews) {
            this.reviews = reviews;
        }
    }

    private static void require(boolean valid) throws DataAccessException {
        if (!valid) {
            throw new DataAccessException("Invalid or unsupported review storage format.");
        }
    }

    private static void replaceFile(Path path, List<SubmitReviewInputData> reviews) throws IOException {
        JsonArray rows = new JsonArray();
        for (SubmitReviewInputData review : reviews) {
            JsonObject row = new JsonObject();
            row.addProperty("courseCode", review.courseCode);
            row.addProperty("term", review.term);
            row.addProperty("enjoyment", review.enjoyment);
            row.addProperty("difficulty", review.difficulty);
            row.addProperty("workload", review.workload);
            row.addProperty("comment", review.comment);
            row.addProperty("profileId", review.profileId == null ? "" : review.profileId);
            rows.add(row);
        }
        JsonObject document = new JsonObject();
        document.addProperty("schemaVersion", 2);
        document.add("reviews", rows);
        String contents = JSON.toJson(document);
        Path temporary = Files.createTempFile(path.getParent(), ".reviews-", ".tmp");
        try {
            Files.writeString(temporary, contents);
            Files.move(temporary, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException | SecurityException ex) {
            try {
                Files.deleteIfExists(temporary);
            } catch (IOException | SecurityException cleanup) {
                ex.addSuppressed(cleanup);
            }
            throw ex;
        }
    }

}
