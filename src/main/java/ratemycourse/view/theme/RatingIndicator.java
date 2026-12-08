package ratemycourse.view.theme;

import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.RoundRectangle2D;
import javax.swing.Icon;
import javax.swing.JLabel;
import javax.swing.SwingConstants;

/** A neutral five-segment scale paired with the exact, already formatted presenter value. */
public final class RatingIndicator extends JLabel {
    public RatingIndicator(String metric, String display) {
        super(display, SwingConstants.TRAILING);
        setFont(Theme.ACTION.deriveFont(16f));
        setForeground(Theme.NAVY);
        setIconTextGap(Theme.MD);
        Icon scale = scale(display);
        setIcon(scale);
        getAccessibleContext().setAccessibleName(metric + ": " + display + (scale == null ? "" : " out of 5"));
    }

    private static Icon scale(String display) {
        if (!display.matches("[1-5](\\.[0-9]+)?")) {
            return null;
        }
        double value = Double.parseDouble(display);
        return value <= 5 ? new Scale(value) : null;
    }

    /** The number of filled segments represents magnitude, including fractional averages. */
    private static final class Scale implements Icon {
        private static final int SEGMENT = Theme.LG;
        private static final int GAP = 4;
        private final double value;

        Scale(double value) {
            this.value = value;
        }

        @Override
        public int getIconWidth() {
            return 5 * (SEGMENT + GAP) - GAP;
        }

        @Override
        public int getIconHeight() {
            return 10;
        }

        @Override
        public void paintIcon(Component c, Graphics graphics, int x, int y) {
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                for (int index = 0; index < 5; index++) {
                    int start = x + index * (SEGMENT + GAP);
                    RoundRectangle2D segment = new RoundRectangle2D.Double(start, y, SEGMENT, getIconHeight(), 4, 4);
                    g.setColor(Theme.LINE);
                    g.fill(segment);
                    Graphics2D fill = (Graphics2D) g.create();
                    try {
                        double fraction = Math.max(0, Math.min(1, value - index));
                        fill.clipRect(start, y, (int) Math.round(fraction * SEGMENT), getIconHeight());
                        fill.setColor(Theme.BLUE);
                        fill.fill(segment);
                    }
                    finally {
                        fill.dispose();
                    }
                }
            }
            finally {
                g.dispose();
            }
        }
    }
}
