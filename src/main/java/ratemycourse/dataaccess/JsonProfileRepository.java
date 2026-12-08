package ratemycourse.dataaccess;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.Strictness;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.HashSet;
import java.util.Set;
import ratemycourse.entity.ProfileDirectory;
import ratemycourse.usecase.gateway.DataAccessException;
import ratemycourse.usecase.gateway.ProfileRepository;

/** Stores selectable identities separately from saved courses and reviews. */
public final class JsonProfileRepository implements ProfileRepository {
    // Java file locks coordinate processes, but overlapping locks within one JVM throw instead of waiting.
    private static final Object WRITERS = new Object();
    private final Path path;

    public JsonProfileRepository(Path path) {
        this.path = path.toAbsolutePath().normalize();
    }

    @Override
    public ProfileDirectory load() throws DataAccessException {
        try (JsonReader reader = new JsonReader(Files.newBufferedReader(path))) {
            reader.setStrictness(Strictness.STRICT);
            reader.beginObject();
            boolean versionSeen = false;
            Set<String> names = null;
            String active = null;
            while (reader.hasNext()) {
                String field = reader.nextName();
                if ("schemaVersion".equals(field) && !versionSeen) {
                    require(reader.peek() == JsonToken.NUMBER && "1".equals(reader.nextString()));
                    versionSeen = true;
                } else if ("profiles".equals(field) && names == null) {
                    names = new HashSet<>();
                    reader.beginArray();
                    while (reader.hasNext()) {
                        require(reader.peek() == JsonToken.STRING && names.add(reader.nextString()));
                    }
                    reader.endArray();
                } else if ("lastActiveProfile".equals(field) && active == null) {
                    require(reader.peek() == JsonToken.STRING);
                    active = reader.nextString();
                } else {
                    throw new IllegalArgumentException("Unexpected or duplicate profile field.");
                }
            }
            reader.endObject();
            require(versionSeen && names != null && names.contains(active) && reader.peek() == JsonToken.END_DOCUMENT);
            return new ProfileDirectory(names, active);
        } catch (NoSuchFileException ex) {
            if (Files.notExists(path, LinkOption.NOFOLLOW_LINKS)) {
                return ProfileDirectory.initial();
            }
            throw new DataAccessException("The profile list could not be read.", ex);
        } catch (IOException | IllegalArgumentException | IllegalStateException | SecurityException ex) {
            throw new DataAccessException("The profile list is unreadable or invalid.", ex);
        }
    }

    @Override
    public ProfileDirectory update(Set<String> names, String selection) throws DataAccessException {
        synchronized (WRITERS) {
            Path lock = path.resolveSibling(path.getFileName() + ".lock");
            try {
                Files.createDirectories(path.getParent());
                try (FileChannel channel = FileChannel.open(lock, StandardOpenOption.CREATE, StandardOpenOption.WRITE,
                        LinkOption.NOFOLLOW_LINKS); FileLock held = channel.lock()) {
                    if (Files.isSymbolicLink(path)) {
                        throw new IOException("Cannot replace a profile list through a symbolic link.");
                    }
                    ProfileDirectory current = load();
                    ProfileDirectory next = current.merge(names, selection);
                    if (next != current) {
                        persist(next);
                    }
                    return next;
                }
            } catch (IOException | SecurityException ex) {
                throw new DataAccessException("The selected profile could not be saved.", ex);
            }
        }
    }

    private void persist(ProfileDirectory directory) throws IOException {
        JsonObject document = new JsonObject();
        document.addProperty("schemaVersion", 1);
        JsonArray names = new JsonArray();
        directory.names.stream().sorted().forEach(names::add);
        document.add("profiles", names);
        document.addProperty("lastActiveProfile", directory.active);
        Path temporary = Files.createTempFile(path.getParent(), ".profiles-", ".tmp");
        try {
            Files.writeString(temporary, document.toString());
            Files.move(temporary, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static void require(boolean valid) {
        if (!valid) {
            throw new IllegalArgumentException("Invalid profile list.");
        }
    }
}
