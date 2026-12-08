package ratemycourse.view;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.event.ActionEvent;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.KeyEvent;
import java.awt.event.HierarchyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPopupMenu;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.ListSelectionModel;
import javax.swing.SwingWorker;
import javax.swing.Timer;
import javax.swing.ToolTipManager;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import ratemycourse.usecase.gateway.DataAccessException;
import ratemycourse.usecase.search.CourseData;
import ratemycourse.usecase.search.CourseSelection;
import ratemycourse.view.theme.CourseListRenderer;
import ratemycourse.view.theme.DashboardUi;
import ratemycourse.view.theme.Theme;

/** Keeps keyboard focus in the editor while the user browses catalogue suggestions. */
final class CoursePicker {
    private final CourseSelection selection;
    private final JTextField field;
    private final JPopupMenu popup;
    private final DefaultListModel<CourseData> rows = new DefaultListModel<>();
    private final JList<CourseData> choices = new JList<>(rows);
    private final JLabel hint = DashboardUi.status("Course suggestions status");
    private final Timer debounce = new Timer(300, event -> search());
    private SwingWorker<List<CourseData>, Void> request;
    private long revision;

    CoursePicker(JTextField field, CourseSelection selection) {
        this(field, selection, new JPopupMenu());
    }

    CoursePicker(JTextField field, CourseSelection selection, JPopupMenu popup) {
        this.popup = popup;
        this.field = field;
        this.selection = selection;
        if (selection == null) {
            return;
        }
        debounce.setRepeats(false);
        field.getAccessibleContext().setAccessibleDescription("Type a course code or title. Use the arrow keys and Enter to choose.");
        // The suggestion already displays both lines. A renderer tooltip can outlive the popup on Enter.
        ToolTipManager.sharedInstance().unregisterComponent(choices);
        choices.setCellRenderer(new CourseListRenderer<>(CourseData::getCode, CourseData::getName));
        choices.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        choices.setFocusable(false);
        choices.getAccessibleContext().setAccessibleName("Course suggestions");
        choices.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent event) {
                int index = choices.locationToIndex(event.getPoint());
                if (index >= 0 && choices.getCellBounds(index, index).contains(event.getPoint())) {
                    choices.setSelectedIndex(index);
                    accept();
                }
            }
        });
        popup.setFocusable(false);
        popup.setLayout(new BorderLayout());
        popup.add(choices, BorderLayout.CENTER);
        popup.add(hint, BorderLayout.SOUTH);
        hint.setBorder(BorderFactory.createEmptyBorder(Theme.XS, Theme.SM, Theme.XS, Theme.SM));
        field.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent event) { changed(); }
            public void removeUpdate(DocumentEvent event) { changed(); }
            public void changedUpdate(DocumentEvent event) { changed(); }
        });
        field.addFocusListener(new FocusAdapter() {
            @Override
            public void focusLost(FocusEvent event) {
                dismiss();
            }
        });
        field.addHierarchyListener(event -> {
            if ((event.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) != 0 && !field.isShowing()) {
                dismiss();
            }
        });
        bind(KeyEvent.VK_DOWN, "Next course", () -> move(1));
        bind(KeyEvent.VK_UP, "Previous course", () -> move(-1));
        bind(KeyEvent.VK_ESCAPE, "Dismiss suggestions", this::dismiss);
        bind(KeyEvent.VK_ENTER, "Choose course", () -> {
            if (popup.isVisible() && choices.getSelectedIndex() >= 0) {
                accept();
            } else {
                dismiss();
                field.postActionEvent();
            }
        });
    }

    String resolve(String snapshot) throws DataAccessException {
        return selection == null ? snapshot : selection.resolve(snapshot);
    }

    private void bind(int key, String name, Runnable action) {
        field.getInputMap().put(KeyStroke.getKeyStroke(key, 0), name);
        field.getActionMap().put(name, new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent event) {
                action.run();
            }
        });
    }

    private void move(int direction) {
        if (popup.isVisible() && !rows.isEmpty()) {
            int index = Math.max(0, Math.min(rows.size() - 1, choices.getSelectedIndex() + direction));
            choices.setSelectedIndex(index);
            choices.ensureIndexIsVisible(index);
        } else {
            changed();
        }
    }

    private void accept() {
        CourseData course = choices.getSelectedValue();
        if (course != null) {
            field.setText(course.getCode());
        }
        dismiss();
    }

    void dismiss() {
        revision++;
        debounce.stop();
        if (request != null) {
            request.cancel(true);
        }
        popup.setVisible(false);
        rows.clear();
    }

    private void changed() {
        dismiss();
        if (field.hasFocus() && field.isEnabled() && field.getText().strip().length() >= 2) {
            debounce.restart();
        }
    }

    private void search() {
        long version = revision;
        String query = field.getText();
        request = new SwingWorker<>() {
            private String message = "↑ ↓ to browse   ·   Enter to choose";

            @Override
            protected List<CourseData> doInBackground() throws DataAccessException {
                List<CourseData> matches = selection.suggestions(query);
                if (matches.isEmpty()) {
                    message = "No matches. Try a shorter code or a course title.";
                    if (query.strip().matches("(?i)[a-z]{2,5}[0-9]{3}[a-z]?[0-9]?")) {
                        String shorter = query.strip().replaceFirst("(?i)[0-9][a-z]?[0-9]?$", "");
                        matches = selection.suggestions(shorter);
                        if (!matches.isEmpty()) {
                            message = "No exact match. Nearby course codes are shown.";
                        }
                    }
                }
                return matches;
            }

            @Override
            protected void done() {
                if (revision != version || !field.isShowing() || !field.hasFocus() || !field.isEnabled()) {
                    return;
                }
                try {
                    get().forEach(rows::addElement);
                } catch (CancellationException exception) {
                    return;
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    return;
                } catch (ExecutionException exception) {
                    message = "Catalogue unavailable. Edit the search or press ↓ to retry.";
                }
                hint.setText(message);
                popup.setPopupSize(new Dimension(Math.max(340, field.getWidth()),
                        choices.getPreferredSize().height + hint.getPreferredSize().height + 6));
                popup.show(field, 0, field.getHeight());
            }
        };
        request.execute();
    }
}
