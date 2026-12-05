package ratemycourse.interfaceadapter;

import java.beans.PropertyChangeListener;
import java.beans.PropertyChangeSupport;
import java.util.Objects;

/** The active application screen. The Swing shell changes this state on the event-dispatch thread. */
public final class ViewManagerModel {
    public enum Screen {
        SEARCH("Find courses"), COMPARE("Compare courses"), SUBMIT_REVIEW("Submit review"), SAVED_COURSES("Saved courses");

        public final String title;

        Screen(String title) {
            this.title = title;
        }
    }

    private final PropertyChangeSupport changes = new PropertyChangeSupport(this);
    private Screen active = Screen.SEARCH;

    public Screen getActive() {
        return active;
    }

    public void navigateTo(Screen screen) {
        Screen previous = active;
        active = Objects.requireNonNull(screen);
        changes.firePropertyChange("active", previous, active);
    }

    public void addListener(PropertyChangeListener listener) {
        changes.addPropertyChangeListener(listener);
    }
}
