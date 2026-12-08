package ratemycourse.usecase.gateway;

import java.util.Set;
import ratemycourse.entity.ProfileDirectory;

/** Atomically merges names into the latest directory. A null selection preserves the last active profile. */
public interface ProfileRepository {
    ProfileDirectory load() throws DataAccessException;

    ProfileDirectory update(Set<String> names, String selection) throws DataAccessException;
}
