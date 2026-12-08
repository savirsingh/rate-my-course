package ratemycourse.entity;

import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Immutable, case-sensitive selectable identities and the most recently selected identity. */
public final class ProfileDirectory {
    public static final String DEFAULT = "demo-profile";
    private static final Pattern SEEDED_REVIEWER = Pattern.compile("demo-reviewer-([0-9]{3})");
    public final Set<String> names;
    public final String active;

    public ProfileDirectory(Collection<String> names, String active) {
        this.names = Set.copyOf(names);
        this.active = selectableName(active);
        if (!this.names.contains(this.active) || !this.names.contains(DEFAULT)) {
            throw new IllegalArgumentException("Missing active or default profile.");
        }
        for (String name : this.names) {
            if (!name.equals(selectableName(name))) {
                throw new IllegalArgumentException("Invalid stored profile name.");
            }
        }
    }

    public static ProfileDirectory initial() {
        return new ProfileDirectory(Set.of(DEFAULT), DEFAULT);
    }

    public static boolean isSeededReviewer(String name) {
        Matcher match = SEEDED_REVIEWER.matcher(name);
        if (!match.matches()) {
            return false;
        }
        int number = Integer.parseInt(match.group(1));
        return number >= 1 && number <= 240;
    }

    public static String selectableName(String raw) {
        String name = SavedCourseList.normalizeProfileId(raw);
        if (isSeededReviewer(name)) {
            throw new IllegalArgumentException("That name belongs to a synthetic reviewer. Choose another name.");
        }
        return name;
    }

    /** A null selection imports names while retaining the current active identity. */
    public ProfileDirectory merge(Collection<String> additions, String selection) {
        String next = selection == null ? active : selectableName(selection);
        Set<String> combined = new HashSet<>(names);
        combined.add(next);
        for (String name : additions) {
            combined.add(selectableName(name));
        }
        return next.equals(active) && combined.equals(names) ? this : new ProfileDirectory(combined, next);
    }
}
