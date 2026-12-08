package ratemycourse.view;

import java.awt.Component;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import javax.swing.JList;
import javax.swing.JPopupMenu;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;
import ratemycourse.entity.Course;
import ratemycourse.usecase.gateway.CourseSearchPage;
import ratemycourse.usecase.search.CourseSelection;

import static org.junit.jupiter.api.Assertions.*;

class CoursePickerTest {
    @Test
    void escapeDuringLookupKeepsThePopupClosedAfterTheAdapterReturns() throws Exception {
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch returned = new CountDownLatch(1);
        CountDownLatch shown = new CountDownLatch(1);
        CourseSelection selection = new CourseSelection((query, page, size) -> {
            entered.countDown();
            try {
                release.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException ignored) {
                // A cancelled lookup may still return a valid catalogue result.
            }
            returned.countDown();
            return new CourseSearchPage(List.of(new Course("CSC207H1", "Software design", "", null, List.of())), 1, page, size);
        });
        JTextField field = new JTextField() {
            public boolean hasFocus() { return true; }
            public boolean isShowing() { return true; }
        };
        JPopupMenu popup = new JPopupMenu() {
            public void show(Component owner, int x, int y) { shown.countDown(); }
        };
        SwingUtilities.invokeAndWait(() -> {
            new CoursePicker(field, selection, popup);
            field.setText("software");
        });
        try {
            assertTrue(entered.await(5, TimeUnit.SECONDS));
            SwingUtilities.invokeAndWait(() -> field.getActionMap().get("Dismiss suggestions").actionPerformed(null));
        } finally {
            release.countDown();
        }
        assertTrue(returned.await(5, TimeUnit.SECONDS));
        assertFalse(shown.await(250, TimeUnit.MILLISECONDS));
        assertEquals("software", field.getText());
    }

    @Test
    void typingIsDebouncedAndALateResultCannotReplaceTheLatestKeyboardChoice() throws Exception {
        CountDownLatch first = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch shown = new CountDownLatch(1);
        AtomicInteger reads = new AtomicInteger();
        CourseSelection selection = new CourseSelection((query, page, size) -> {
            assertFalse(SwingUtilities.isEventDispatchThread());
            reads.incrementAndGet();
            if ("old".equals(query)) {
                first.countDown();
                try {
                    release.await(5, TimeUnit.SECONDS);
                } catch (InterruptedException ignored) {
                    // Simulate an adapter which still returns a result after cancellation.
                }
            }
            Course course = new Course("old".equals(query) ? "CSC207H1" : "PSY100H1", query, "", null, List.of());
            return new CourseSearchPage(List.of(course), 1, page, size);
        });
        JTextField field = new JTextField() {
            public boolean hasFocus() { return true; }
            public boolean isShowing() { return true; }
        };
        JPopupMenu popup = new JPopupMenu() {
            private boolean open;
            public void show(Component owner, int x, int y) {
                open = true;
                shown.countDown();
            }
            public boolean isVisible() { return open; }
            public void setVisible(boolean visible) { open = visible; }
        };
        SwingUtilities.invokeAndWait(() -> {
            new CoursePicker(field, selection, popup);
            field.setText("ol");
            field.setText("old");
        });
        try {
            assertTrue(first.await(5, TimeUnit.SECONDS));
            SwingUtilities.invokeAndWait(() -> field.setText("psychology"));
            assertTrue(shown.await(5, TimeUnit.SECONDS));
            SwingUtilities.invokeAndWait(() -> {
                JList<?> list = (JList<?>) popup.getComponent(0);
                assertEquals(1, list.getModel().getSize());
                assertFalse(java.util.Arrays.asList(list.getMouseListeners()).contains(javax.swing.ToolTipManager.sharedInstance()));
                assertNull(field.getToolTipText());
                field.getActionMap().get("Next course").actionPerformed(null);
                field.getActionMap().get("Choose course").actionPerformed(null);
                assertEquals("PSY100H1", field.getText());
                assertFalse(popup.isVisible());
                field.setText("cancelled");
                field.getActionMap().get("Dismiss suggestions").actionPerformed(null);
            });
            assertEquals(2, reads.get());
        } finally {
            release.countDown();
        }
    }
}
