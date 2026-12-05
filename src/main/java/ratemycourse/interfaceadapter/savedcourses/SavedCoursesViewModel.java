package ratemycourse.interfaceadapter.savedcourses;

import java.beans.PropertyChangeListener;
import java.beans.PropertyChangeSupport;
import java.util.List;

/** Immutable display snapshots, published on the calling thread like the other feature models. */
public final class SavedCoursesViewModel {
    private final PropertyChangeSupport changes = new PropertyChangeSupport(this);
    private volatile State state = new State(List.of(), "Open Saved courses to load your list.", "", "");

    public State getState() {
        return state;
    }

    public void addListener(PropertyChangeListener listener) {
        changes.addPropertyChangeListener(listener);
    }

    public void removeListener(PropertyChangeListener listener) {
        changes.removePropertyChangeListener(listener);
    }

    void show(State next) {
        State previous = state;
        state = next;
        changes.firePropertyChange("state", previous, next);
    }

    public static final class State {
        public final List<Row> courses;
        public final String message;
        public final String error;
        public final String notice;

        State(List<Row> courses, String message, String error, String notice) {
            this.courses = List.copyOf(courses);
            this.message = message;
            this.error = error;
            this.notice = notice;
        }
    }

    public static final class Row {
        public final String code;
        public final String label;
        public final String details;

        Row(String code, String label, String details) {
            this.code = code;
            this.label = label;
            this.details = details;
        }
    }
}
