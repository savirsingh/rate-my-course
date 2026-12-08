package ratemycourse.usecase.gateway;

import java.util.Set;

/** Attributed identities already present in one existing data source. */
@FunctionalInterface
public interface ProfileNameSource {
    Set<String> profileNames() throws DataAccessException;
}
