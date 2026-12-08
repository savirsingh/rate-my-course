package ratemycourse.view;

import java.util.function.Consumer;
import javax.swing.JButton;
import javax.swing.JPanel;
import ratemycourse.view.theme.DashboardUi;

/** Course shortcuts keep navigation in the composition root. */
public final class CourseInspectorActions {
    private final JButton compare = DashboardUi.secondary("Compare course");
    private final JButton write = DashboardUi.secondary("Write review");
    private String code;

    public CourseInspectorActions(Consumer<String> startComparison, Consumer<String> startReview) {
        compare.addActionListener(event -> startComparison.accept(code));
        write.addActionListener(event -> startReview.accept(code));
        select(null);
    }

    JPanel withPrimary(JButton primary) {
        return DashboardUi.adaptiveActions(primary, compare, write);
    }

    void select(String selected) {
        code = selected;
        compare.setEnabled(code != null);
        write.setEnabled(code != null);
    }
}
