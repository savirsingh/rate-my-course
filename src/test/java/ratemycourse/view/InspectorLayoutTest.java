package ratemycourse.view;

import java.awt.BorderLayout;
import java.awt.Rectangle;
import java.util.List;
import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;
import ratemycourse.view.theme.DashboardUi;
import ratemycourse.view.theme.Theme;

import static org.junit.jupiter.api.Assertions.*;

class InspectorLayoutTest {
    @Test
    void footerUsesItsOwnWidthAndKeepsTheSameFocusableButtonsWhenResized() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            JButton remove = DashboardUi.destructive("Remove course");
            JButton compare = DashboardUi.secondary("Compare course");
            JButton review = DashboardUi.secondary("Write review");
            JPanel actions = DashboardUi.adaptiveActions(remove, compare, review);
            JPanel inspector = new JPanel(new BorderLayout());
            inspector.add(actions, BorderLayout.SOUTH);
            for (int width : List.of(560, 265, 560)) {
                inspector.setSize(width, 400);
                inspector.doLayout();
                actions.doLayout();
                assertEquals(width == 560, remove.getY() == review.getY());
                for (JButton button : List.of(remove, compare, review)) {
                    assertEquals(remove.getWidth(), button.getWidth());
                    assertTrue(button.getWidth() >= button.getPreferredSize().width);
                    assertTrue(button.getHeight() >= Theme.CONTROL);
                    assertTrue(new Rectangle(actions.getSize()).contains(button.getBounds()));
                    assertTrue(button.isFocusable());
                }
                assertFalse(remove.getBounds().intersects(compare.getBounds()));
                assertFalse(compare.getBounds().intersects(review.getBounds()));
            }
            CourseInspectorBody body = new CourseInspectorBody();
            assertTrue(body.getScrollableTracksViewportWidth());
            assertFalse(body.getScrollableTracksViewportHeight());
            assertEquals(Theme.MD, body.getInsets().right);
        });
    }
}
