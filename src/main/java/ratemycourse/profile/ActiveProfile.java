package ratemycourse.profile;

import java.beans.PropertyChangeListener;
import java.beans.PropertyChangeSupport;
import java.util.Set;
import ratemycourse.entity.ProfileDirectory;

/** Observable profile selection shared by review submission and saved courses. */
public final class ActiveProfile {
    private final PropertyChangeSupport changes = new PropertyChangeSupport(this);
    private volatile ProfileDirectory directory;

    public ActiveProfile(String initialId) {
        this(ProfileDirectory.initial().merge(Set.of(), ProfileDirectory.selectableName(initialId)));
    }

    public ActiveProfile(ProfileDirectory initial) {
        directory = initial;
    }

    public ProfileDirectory snapshot() {
        return directory;
    }

    public String getId() {
        return directory.active;
    }

    public Set<String> getProfiles() {
        return directory.names;
    }

    public synchronized void selectOrCreate(String profileId) {
        apply(directory.merge(Set.of(), ProfileDirectory.selectableName(profileId)));
    }

    public synchronized void apply(ProfileDirectory next) {
        String previous = directory.active;
        directory = next;
        changes.firePropertyChange("activeProfile", previous, next.active);
    }

    public void addListener(PropertyChangeListener listener) {
        changes.addPropertyChangeListener(listener);
    }

    public void removeListener(PropertyChangeListener listener) {
        changes.removePropertyChangeListener(listener);
    }
}
