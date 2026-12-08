package ratemycourse.usecase.profile;

import java.util.Set;
import ratemycourse.entity.ProfileDirectory;
import ratemycourse.usecase.gateway.DataAccessException;

/** Commits a selection before the UI publishes it to saved courses and review submission. */
@FunctionalInterface
public interface SelectProfile {
    SelectProfile IN_MEMORY = (current, name) -> current.merge(Set.of(), ProfileDirectory.selectableName(name));

    ProfileDirectory select(ProfileDirectory current, String name) throws DataAccessException;
}
