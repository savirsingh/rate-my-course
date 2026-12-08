package ratemycourse.view.theme;

import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Container;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.LayoutManager;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import javax.swing.BorderFactory;
import javax.swing.ButtonModel;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.ScrollPaneConstants;
import javax.swing.SwingConstants;
import javax.swing.border.AbstractBorder;
import javax.swing.plaf.basic.BasicButtonUI;
import javax.swing.plaf.basic.BasicGraphicsUtils;
import javax.swing.plaf.basic.BasicSplitPaneDivider;
import javax.swing.plaf.basic.BasicSplitPaneUI;

/** Opt-in Swing controls. Nothing here installs application-wide defaults. */
public final class DashboardUi {
    private DashboardUi() {
    }

    public static void page(JPanel panel) {
        panel.setBackground(Theme.CANVAS);
        panel.setBorder(BorderFactory.createEmptyBorder(Theme.LG, Theme.XL, Theme.LG, Theme.XL));
    }

    public static JLabel text(String value, Font font, Color color) {
        JLabel label = new JLabel();
        // Catalogue values and error messages are literal text, including any HTML-looking title.
        label.putClientProperty("html.disable", Boolean.TRUE);
        label.setText(value);
        label.setFont(font);
        label.setForeground(color);
        return label;
    }

    public static JLabel section(String title) {
        return text(title, Theme.SECTION, Theme.NAVY);
    }

    public static JPanel panel(LayoutManager layout) {
        JPanel panel = new JPanel(layout);
        panel.setOpaque(false);
        return panel;
    }

    public static JPanel card(LayoutManager layout, int padding) {
        return surface(layout, Theme.PAPER, Theme.LINE, padding);
    }

    private static JPanel surface(LayoutManager layout, Color fill, Color edge, int padding) {
        JPanel panel = new JPanel(layout) {
            @Override
            protected void paintComponent(Graphics graphics) {
                super.paintComponent(graphics);
                round(graphics, this, fill, edge, Theme.RADIUS, false);
            }
        };
        panel.setOpaque(false);
        panel.setBackground(fill);
        panel.setBorder(BorderFactory.createEmptyBorder(padding, padding, padding, padding));
        return panel;
    }

    public static JPanel heading(String title, String... sources) {
        JPanel context = panel(new GridLayout(0, 1));
        for (String source : sources) {
            JLabel label = text(source, Theme.SMALL, Theme.PAPER);
            label.setHorizontalAlignment(SwingConstants.TRAILING);
            context.add(label);
        }
        return headingWithContext(title, context);
    }

    public static JPanel headingWithContext(String title, JComponent context) {
        JPanel header = surface(new BorderLayout(Theme.LG, 0), Theme.NAVY, Theme.NAVY, Theme.LG);
        header.add(text(title, Theme.TITLE, Theme.PAPER), BorderLayout.WEST);
        header.add(context, BorderLayout.CENTER);
        return header;
    }

    public static JTextField input(int columns) {
        JTextField field = new JTextField(columns);
        field.setFont(Theme.BODY);
        field.setBackground(Theme.PAPER);
        field.setForeground(Theme.INK);
        field.setSelectionColor(Theme.TINT);
        field.setBorder(BorderFactory.createCompoundBorder(new AbstractBorder() {
            @Override
            public void paintBorder(Component c, Graphics g, int x, int y, int width, int height) {
                round(g, c, null, c.hasFocus() ? Theme.BLUE : Theme.FIELD_EDGE, Theme.SM, c.hasFocus());
            }
        }, BorderFactory.createEmptyBorder(Theme.SM, Theme.MD, Theme.SM, Theme.MD)));
        field.addFocusListener(new FocusAdapter() {
            @Override
            public void focusGained(FocusEvent event) {
                field.repaint();
            }

            @Override
            public void focusLost(FocusEvent event) {
                field.repaint();
            }
        });
        controlHeight(field);
        return field;
    }

    public static JTextField searchField(int columns) {
        JTextField field = input(columns);
        field.setToolTipText("Search by code or title. Use title:mat to search only course titles.");
        return field;
    }

    public static JComboBox<String> dropdown(String... options) {
        JComboBox<String> box = new JComboBox<String>(options) {
            @Override
            public Dimension getPreferredSize() {
                Dimension size = super.getPreferredSize();
                return new Dimension(size.width + Theme.LG, Math.max(Theme.CONTROL, size.height));
            }
        };
        box.setFont(Theme.BODY);
        box.setBackground(Theme.PAPER);
        box.setForeground(Theme.INK);
        return box;
    }

    private static void controlHeight(JComponent control) {
        Dimension size = control.getPreferredSize();
        control.setPreferredSize(new Dimension(size.width, Math.max(Theme.CONTROL, size.height)));
    }

    public static JPanel field(String title, JComponent input) {
        JPanel group = panel(new BorderLayout(0, Theme.XS));
        JLabel label = text(title, Theme.LABEL, Theme.MUTED);
        label.setLabelFor(input);
        group.add(label, BorderLayout.NORTH);
        group.add(input, BorderLayout.CENTER);
        return group;
    }

    /** Lay out labelled fields and actions on the same baseline. Positive weights receive spare width. */
    public static void formItem(JPanel form, JComponent item, int column, double weight) {
        GridBagConstraints cell = new GridBagConstraints();
        cell.gridx = column;
        cell.gridy = 0;
        cell.weightx = weight;
        cell.fill = GridBagConstraints.HORIZONTAL;
        cell.anchor = GridBagConstraints.SOUTH;
        cell.insets = new Insets(0, column == 0 ? 0 : Theme.MD, 0, 0);
        form.add(item, cell);
    }

    public static JButton primary(String title) {
        return button(title, Theme.BLUE, Theme.PAPER);
    }

    public static JButton secondary(String title) {
        return button(title, Theme.PAPER, Theme.NAVY);
    }

    public static JButton destructive(String title) {
        return button(title, Theme.ERROR, Theme.PAPER);
    }

    private static JButton button(String title, Color fill, Color ink) {
        JButton button = new JButton(title);
        button.setUI(new BasicButtonUI() {
            @Override
            public Dimension getPreferredSize(JComponent component) {
                Dimension size = super.getPreferredSize(component);
                return new Dimension(size.width + Theme.SM, Math.max(Theme.CONTROL, size.height));
            }

            @Override
            protected void paintText(Graphics graphics, JComponent component, Rectangle bounds, String text) {
                if (component.isEnabled()) {
                    super.paintText(graphics, component, bounds, text);
                }
                else {
                    graphics.setColor(Theme.MUTED);
                    BasicGraphicsUtils.drawStringUnderlineCharAt(graphics, text, -1, bounds.x,
                            bounds.y + graphics.getFontMetrics().getAscent());
                }
            }

            @Override
            public void paint(Graphics graphics, JComponent component) {
                ButtonModel model = button.getModel();
                Color background = fill;
                Color edge = fill.equals(Theme.PAPER) ? Theme.FIELD_EDGE : fill;
                if (!model.isEnabled()) {
                    background = Theme.CANVAS;
                    edge = Theme.LINE;
                }
                else if (model.isPressed() || model.isRollover()) {
                    background = fill.equals(Theme.PAPER) ? Theme.TINT : fill.darker();
                }
                round(graphics, button, background, edge, Theme.SM, false);
                super.paint(graphics, component);
                if (button.hasFocus()) {
                    Graphics2D focus = (Graphics2D) graphics.create(3, 3, button.getWidth() - 6, button.getHeight() - 6);
                    try {
                        focus.setColor(ink);
                        focus.drawRoundRect(0, 0, button.getWidth() - 7, button.getHeight() - 7, Theme.XS, Theme.XS);
                    }
                    finally {
                        focus.dispose();
                    }
                }
            }
        });
        button.setFont(Theme.ACTION);
        button.setForeground(ink);
        button.setOpaque(false);
        button.setContentAreaFilled(false);
        button.setFocusPainted(false);
        button.setRolloverEnabled(true);
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.setBorder(BorderFactory.createEmptyBorder(Theme.SM, Theme.LG, Theme.SM, Theme.LG));
        return button;
    }

    private static void round(Graphics graphics, Component c, Color fill, Color edge, int radius, boolean focused) {
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            if (fill != null) {
                g.setColor(fill);
                g.fillRoundRect(0, 0, c.getWidth() - 1, c.getHeight() - 1, radius, radius);
            }
            g.setColor(edge);
            int inset = focused ? 1 : 0;
            g.setStroke(new BasicStroke(focused ? 2f : 1f));
            g.drawRoundRect(inset, inset, c.getWidth() - 1 - 2 * inset, c.getHeight() - 1 - 2 * inset, radius, radius);
        }
        finally {
            g.dispose();
        }
    }

    public static JScrollPane scroll(JComponent content) {
        JScrollPane scroll = new JScrollPane(content);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getViewport().setBackground(Theme.PAPER);
        scroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.getVerticalScrollBar().setUnitIncrement(Theme.LG);
        return scroll;
    }

    public static JSplitPane split(JComponent left, JComponent right, double leftWeight) {
        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, left, right) {
            private boolean positioned;

            @Override
            public void doLayout() {
                if (!positioned && getWidth() > getDividerSize()) {
                    positioned = true;
                    if (getDividerLocation() < 0) {
                        setDividerLocation(leftWeight);
                    }
                }
                super.doLayout();
            }
        };
        split.setUI(new BasicSplitPaneUI() {
            @Override
            public BasicSplitPaneDivider createDefaultDivider() {
                return new BasicSplitPaneDivider(this) {
                    @Override
                    public void paint(Graphics graphics) {
                        graphics.setColor(Theme.CANVAS);
                        graphics.fillRect(0, 0, getWidth(), getHeight());
                        graphics.setColor(split.isFocusOwner() ? Theme.BLUE : Theme.FIELD_EDGE);
                        graphics.fillRoundRect((getWidth() - 3) / 2, (getHeight() - Theme.XL) / 2, 3, Theme.XL, 3, 3);
                    }
                };
            }
        });
        split.setDividerSize(Theme.MD);
        split.setResizeWeight(leftWeight);
        split.setContinuousLayout(true);
        split.setBorder(null);
        return split;
    }

    public static JTextArea readingArea(String name) {
        JTextArea area = new JTextArea();
        area.setEditable(false);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setFont(Theme.BODY);
        area.setForeground(Theme.INK);
        area.setBackground(Theme.PAPER);
        area.getAccessibleContext().setAccessibleName(name);
        return area;
    }

    /** BorderLayout supplies the footer width before asking for its height. Keep each label at its preferred width. */
    public static JPanel adaptiveActions(JButton... controls) {
        JPanel actions = panel(new GridLayout(1, 1, Theme.SM, Theme.XS) {
            private void fit(Container parent) {
                int count = parent.getComponentCount();
                int widest = 0;
                for (Component control : parent.getComponents()) {
                    widest = Math.max(widest, control.getPreferredSize().width);
                }
                boolean stack = parent.getWidth() > 0 && parent.getWidth() < count * widest + (count - 1) * getHgap();
                setRows(stack ? 0 : 1);
            }

            @Override
            public Dimension preferredLayoutSize(Container parent) {
                fit(parent);
                return super.preferredLayoutSize(parent);
            }

            @Override
            public void layoutContainer(Container parent) {
                fit(parent);
                super.layoutContainer(parent);
            }
        });
        for (JButton control : controls) {
            if (control.isVisible()) {
                actions.add(control);
            }
        }
        return actions;
    }

    public static JPanel actions(JComponent... controls) {
        JPanel actions = panel(new FlowLayout(FlowLayout.TRAILING, Theme.XS, 0));
        for (JComponent control : controls) {
            actions.add(control);
        }
        return actions;
    }

    public static JLabel status(String name) {
        JLabel label = text(" ", Theme.SMALL, Theme.MUTED);
        label.getAccessibleContext().setAccessibleName(name);
        return label;
    }

    public static JPanel state(String title, String message) {
        return state(title, text(message, Theme.SMALL, Theme.MUTED));
    }

    public static JPanel state(String title, JLabel hint) {
        JPanel state = panel(new GridBagLayout());
        JPanel copy = panel(new BorderLayout(0, Theme.XS));
        JLabel heading = section(title);
        heading.setHorizontalAlignment(SwingConstants.CENTER);
        hint.setHorizontalAlignment(SwingConstants.CENTER);
        copy.add(heading, BorderLayout.NORTH);
        copy.add(hint, BorderLayout.CENTER);
        state.add(copy);
        return state;
    }
}
