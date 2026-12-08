package ratemycourse.dataaccess;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import ratemycourse.entity.ProfileDirectory;
import ratemycourse.usecase.gateway.DataAccessException;
import ratemycourse.usecase.gateway.ReviewSubmissionRepository.SaveResult;
import ratemycourse.usecase.profile.ManageProfiles;
import ratemycourse.usecase.submitreview.SubmitReviewInputData;

import static org.junit.jupiter.api.Assertions.*;

class ProfilePersistenceTest {
    @TempDir
    Path directory;

    private JsonProfileRepository registry() {
        return new JsonProfileRepository(directory.resolve("profiles.json"));
    }

    private ManageProfiles profiles() {
        return new ManageProfiles(registry(), new JsonSavedCourseRepository(directory.resolve("saved.json")),
                new JsonReviewRepository(directory.resolve("reviews.json")));
    }

    @Test
    void emptyProfilesSurviveRestartAndExplicitOverrideBecomesLastActive() throws Exception {
        ManageProfiles first = profiles();
        ProfileDirectory state = first.select(first.restore(null).directory, "  Lucas  ");
        first.select(state, "lucas");
        assertEquals(Set.of("Lucas", "lucas", "demo-profile"), profiles().restore(null).directory.names);
        assertEquals("lucas", profiles().restore(null).directory.active);
        assertEquals("Lucas", profiles().restore("Lucas").directory.active);
        assertEquals("Lucas", profiles().restore(null).directory.active);
        assertFalse(Files.exists(directory.resolve("saved.json")));
        assertFalse(Files.exists(directory.resolve("reviews.json")));
    }

    @Test
    void recoveryReadsBothLegacyFilesAndPreservesTheirBytesAndReviewOwnership() throws Exception {
        Path saved = directory.resolve("saved.json");
        Path reviews = directory.resolve("reviews.json");
        new JsonSavedCourseRepository(saved).addIfAbsent("Saved only", "CSC207H1");
        JsonReviewRepository reviewRepository = new JsonReviewRepository(reviews);
        SubmitReviewInputData row = new SubmitReviewInputData("CSC207H1", "Fall 2026", 4, 3, 2, "", "Review only");
        reviewRepository.saveIfUnique(row);
        reviewRepository.saveIfUnique(new SubmitReviewInputData("CSC207H1", "Winter 2026", 3, 2, 1, ""));
        byte[] savedBefore = Files.readAllBytes(saved);
        byte[] reviewsBefore = Files.readAllBytes(reviews);
        ManageProfiles.Startup restored = profiles().restore(null);
        assertEquals("", restored.message);
        assertEquals(Set.of("demo-profile", "Saved only", "Review only"), restored.directory.names);
        profiles().select(restored.directory, "Review only");
        assertEquals("Review only", profiles().restore(null).directory.active);
        assertEquals(SaveResult.DUPLICATE, reviewRepository.saveIfUnique(row));
        assertArrayEquals(savedBefore, Files.readAllBytes(saved));
        assertArrayEquals(reviewsBefore, Files.readAllBytes(reviews));
    }

    @Test
    void reservesExactlyTheGeneratedReviewerIdsDuringRecoveryCreationAndExplicitOverride() throws Exception {
        Set<String> generated = IntStream.rangeClosed(1, 240)
                .mapToObj(n -> String.format(Locale.ROOT, "demo-reviewer-%03d", n)).collect(Collectors.toSet());
        ManageProfiles service = new ManageProfiles(registry(), () -> Set.of("demo-reviewer-241", "demo-reviewer-000"), () -> generated);
        ManageProfiles.Startup startup = service.restore("demo-reviewer-001");
        assertEquals(Set.of("demo-profile", "demo-reviewer-241", "demo-reviewer-000"), startup.directory.names);
        assertEquals("demo-profile", startup.directory.active);
        assertFalse(startup.message.isEmpty());
        assertThrows(IllegalArgumentException.class, () -> service.select(startup.directory, " demo-reviewer-240 "));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{", "{}", "{\"schemaVersion\":2,\"profiles\":[\"demo-profile\"],\"lastActiveProfile\":\"demo-profile\"}",
            "{\"schemaVersion\":1,\"profiles\":[\"demo-profile\",\"demo-profile\"],\"lastActiveProfile\":\"demo-profile\"}",
            "{\"schemaVersion\":1,\"profiles\":[\"demo-profile\"],\"lastActiveProfile\":\"missing\"}",
            "{\"schemaVersion\":1,\"schemaVersion\":1,\"profiles\":[\"demo-profile\"],\"lastActiveProfile\":\"demo-profile\"}"})
    void damagedOrUnrecognizedRegistryIsNeverReplaced(String damaged) throws Exception {
        Path path = directory.resolve("profiles.json");
        Files.writeString(path, damaged);
        new JsonSavedCourseRepository(directory.resolve("saved.json")).addIfAbsent("Lucas", "CSC207H1");
        ManageProfiles.Startup startup = profiles().restore("override");
        assertFalse(startup.message.isEmpty());
        assertTrue(startup.directory.names.contains("Lucas"));
        assertThrows(DataAccessException.class, () -> profiles().select(startup.directory, "Other"));
        assertEquals(damaged, Files.readString(path));
    }

    @Test
    void damagedLegacySourceDoesNotPreventRecoveryFromOtherSource() throws Exception {
        Path reviews = directory.resolve("reviews.json");
        Files.writeString(reviews, "truncated");
        new JsonSavedCourseRepository(directory.resolve("saved.json")).addIfAbsent("Lucas", "CSC207H1");
        ManageProfiles.Startup startup = profiles().restore(null);
        assertFalse(startup.message.isEmpty());
        assertTrue(registry().load().names.contains("Lucas"));
        assertEquals("truncated", Files.readString(reviews));
    }

    @Test
    void failedWriteLeavesPreviouslySelectedProfileAndRegistryIntact() throws Exception {
        ProfileDirectory lucas = registry().update(Set.of(), "Lucas");
        Path path = directory.resolve("profiles.json");
        byte[] before = Files.readAllBytes(path);
        Path lock = directory.resolve("profiles.json.lock");
        Files.delete(lock);
        Files.createDirectory(lock);
        assertThrows(DataAccessException.class, () -> profiles().select(lucas, "Other"));
        assertArrayEquals(before, Files.readAllBytes(path));
        assertEquals("Lucas", profiles().restore(null).directory.active);
    }

    @Test
    void independentWritersRetainEachOthersProfiles() throws Exception {
        ExecutorService writers = Executors.newFixedThreadPool(2);
        try {
            Callable<ProfileDirectory> alice = () -> registry().update(Set.of(), "Alice");
            Future<ProfileDirectory> first = writers.submit(alice);
            Future<ProfileDirectory> second = writers.submit(() -> registry().update(Set.of(), "Lucas"));
            first.get();
            second.get();
            assertEquals(Set.of("demo-profile", "Alice", "Lucas"), registry().load().names);
        } finally {
            writers.shutdownNow();
        }
    }
}
