package ratemycourse.usecase.profile;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import ratemycourse.entity.ProfileDirectory;
import ratemycourse.usecase.gateway.DataAccessException;
import ratemycourse.usecase.gateway.ProfileNameSource;
import ratemycourse.usecase.gateway.ProfileRepository;

public final class ManageProfiles implements SelectProfile {
    private final ProfileRepository repository;
    private final List<ProfileNameSource> legacySources;

    public ManageProfiles(ProfileRepository repository, ProfileNameSource saved, ProfileNameSource reviews) {
        this.repository = repository;
        this.legacySources = List.of(saved, reviews);
    }

    public Startup restore(String override) {
        Set<String> recovered = new HashSet<>();
        List<String> messages = new ArrayList<>();
        for (ProfileNameSource source : legacySources) {
            try {
                source.profileNames().stream().filter(name -> !ProfileDirectory.isSeededReviewer(name)).forEach(recovered::add);
            } catch (DataAccessException ex) {
                messages.add(ex.getMessage());
            }
        }
        String requested = null;
        if (override != null) {
            try {
                requested = ProfileDirectory.selectableName(override);
            } catch (IllegalArgumentException ex) {
                messages.add(ex.getMessage());
            }
        }
        ProfileDirectory directory = ProfileDirectory.initial();
        try {
            directory = repository.load();
            if (directory.merge(recovered, requested) != directory) {
                directory = repository.update(recovered, requested);
            }
        } catch (DataAccessException ex) {
            messages.add(ex.getMessage());
            directory = directory.merge(recovered, null);
        }
        return new Startup(directory, String.join(" ", messages));
    }

    @Override
    public ProfileDirectory select(ProfileDirectory current, String rawName) throws DataAccessException {
        return repository.update(current.names, ProfileDirectory.selectableName(rawName));
    }

    public static final class Startup {
        public final ProfileDirectory directory;
        public final String message;

        public Startup(ProfileDirectory directory, String message) {
            this.directory = directory;
            this.message = message;
        }
    }
}
