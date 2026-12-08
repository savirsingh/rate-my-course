package ratemycourse.view;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.Rectangle;
import javax.swing.BorderFactory;
import javax.swing.JPanel;
import javax.swing.Scrollable;
import javax.swing.SwingConstants;
import ratemycourse.view.theme.Theme;

/** Wraps metadata and review text to the visible width as the inspector divider or window moves. */
final class CourseInspectorBody extends JPanel implements Scrollable {
    CourseInspectorBody() {
        super(new BorderLayout(0, Theme.SM));
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(0, 0, Theme.MD, Theme.MD));
    }

    @Override
    public Dimension getPreferredScrollableViewportSize() {
        return getPreferredSize();
    }

    @Override
    public int getScrollableUnitIncrement(Rectangle visible, int orientation, int direction) {
        return Theme.LG;
    }

    @Override
    public int getScrollableBlockIncrement(Rectangle visible, int orientation, int direction) {
        return Math.max(Theme.LG, (orientation == SwingConstants.VERTICAL ? visible.height : visible.width) - Theme.LG);
    }

    @Override
    public boolean getScrollableTracksViewportWidth() {
        return true;
    }

    @Override
    public boolean getScrollableTracksViewportHeight() {
        return false;
    }
}
