package ratemycourse.view;

import java.awt.BorderLayout;
import java.awt.GridBagLayout;
import java.beans.PropertyChangeListener;
import java.util.concurrent.ExecutionException;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import ratemycourse.interfaceadapter.compare.CompareCoursesController;
import ratemycourse.interfaceadapter.compare.CompareCoursesViewModel;
import ratemycourse.interfaceadapter.compare.CompareCoursesViewModel.State;
import ratemycourse.usecase.gateway.DataAccessException;
import ratemycourse.usecase.search.CourseSelection;
import ratemycourse.view.theme.DashboardUi;
import ratemycourse.view.theme.Theme;

public final class CompareCoursesView extends JPanel {
    private final JTextField first = DashboardUi.input(10);
    private final JTextField second = DashboardUi.input(10);
    private final JButton compare = DashboardUi.primary("Compare");
    private final JLabel status = DashboardUi.status("Comparison status");
    private final JPanel results = DashboardUi.panel(new BorderLayout());
    private final CompareCoursesController controller;
    private final CompareCoursesViewModel model;
    private final CoursePicker firstPicker;
    private final CoursePicker secondPicker;
    private final ReviewInspector firstReviews;
    private final ReviewInspector secondReviews;
    private long generation;
    private String lastFirstCode;
    private String lastSecondCode;
    private boolean refreshPending;
    private State renderedState;
    private final PropertyChangeListener listener = event -> SwingUtilities.invokeLater(this::renderWhenReady);

    public CompareCoursesView(CompareCoursesController controller, CompareCoursesViewModel model, String catalogLabel) {
        this(controller, model, catalogLabel, null);
    }

    public CompareCoursesView(CompareCoursesController controller, CompareCoursesViewModel model, String catalogLabel,
            CourseSelection selection) {
        this(controller, model, catalogLabel, selection, null, null);
    }

    public CompareCoursesView(CompareCoursesController controller, CompareCoursesViewModel model, String catalogLabel,
            CourseSelection selection, ReviewInspector firstReviews, ReviewInspector secondReviews) {
        super(new BorderLayout(0, Theme.MD));
        firstPicker = new CoursePicker(first, selection);
        secondPicker = new CoursePicker(second, selection);
        this.controller = controller;
        this.model = model;
        this.firstReviews = firstReviews;
        this.secondReviews = secondReviews;
        DashboardUi.page(this);
        JPanel heading = DashboardUi.panel(new BorderLayout(0, Theme.MD));
        heading.add(DashboardUi.heading("Compare courses", "Catalogue  ·  " + catalogLabel,
                "Review source: " + model.reviewSource), BorderLayout.NORTH);
        JPanel inputs = DashboardUi.card(new GridBagLayout(), Theme.MD);
        DashboardUi.formItem(inputs, DashboardUi.field("First course code or title", first), 0, 1);
        DashboardUi.formItem(inputs, DashboardUi.field("Second course code or title", second), 1, 1);
        DashboardUi.formItem(inputs, compare, 2, 0);
        heading.add(inputs, BorderLayout.CENTER);
        add(heading, BorderLayout.NORTH);
        add(results, BorderLayout.CENTER);
        compare.addActionListener(event -> compare(first.getText(), second.getText()));
        first.addActionListener(event -> compare.doClick());
        second.addActionListener(event -> compare.doClick());
    }

    @Override
    public void addNotify() {
        super.addNotify();
        model.addListener(listener);
        renderWhenReady();
    }

    @Override
    public void removeNotify() {
        model.removeListener(listener);
        super.removeNotify();
    }

    /** Called on the EDT after a confirmed submission, including one that finishes while a comparison is running. */
    public void reviewsChanged() {
        refreshPending = lastFirstCode != null;
        refreshIfNeeded();
    }

    /** Refresh the last requested pair on return, leaving any edits in the input fields intact. */
    public void refreshIfNeeded() {
        if (refreshPending && isVisible() && compare.isEnabled()) {
            refreshPending = false;
            compare(lastFirstCode, lastSecondCode);
        }
    }

    public void startFrom(String code) {
        generation++;
        clearReviews();
        first.setText(code);
        second.setText("");
        lastFirstCode = null;
        lastSecondCode = null;
        refreshPending = false;
        model.showError("");
        render(model.getState());
        second.setEnabled(true);
        SwingUtilities.invokeLater(second::requestFocusInWindow);
    }

    private void compare(String firstCode, String secondCode) {
        firstPicker.dismiss();
        secondPicker.dismiss();
        clearReviews();
        long request = generation;
        lastFirstCode = firstCode;
        lastSecondCode = secondCode;
        setBusy(true);
        renderedState = null;
        status.setForeground(Theme.MUTED);
        showMessage("Loading comparison…", "Checking courses. The catalog may take a minute to wake up.");
        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() {
                try {
                    String left = firstPicker.resolve(firstCode);
                    String right = secondPicker.resolve(secondCode);
                    if (left.equalsIgnoreCase(right)) {
                        model.showError("Choose two different courses.");
                    } else {
                        controller.compare(left, right);
                    }
                } catch (DataAccessException exception) {
                    model.showError(exception.getMessage());
                }
                return null;
            }

            @Override
            protected void done() {
                try {
                    get();
                }
                catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    model.showError("Comparison was interrupted. Please retry.");
                }
                catch (ExecutionException exception) {
                    model.showError("Comparison could not finish. Please retry.");
                }
                if (request != generation) {
                    model.showError("");
                } else if (model.getState().courses.size() == 2) {
                    lastFirstCode = model.getState().courses.get(0).code;
                    lastSecondCode = model.getState().courses.get(1).code;
                }
                setBusy(false);
                refreshIfNeeded();
                renderWhenReady();
            }
        }.execute();
    }

    private void clearReviews() {
        if (firstReviews != null) {
            firstReviews.select(null);
        }
        if (secondReviews != null) {
            secondReviews.select(null);
        }
    }

    private void renderWhenReady() {
        if (compare.isEnabled() && !refreshPending) {
            State state = model.getState();
            if (state != renderedState) {
                render(state);
                renderedState = state;
            }
        }
    }

    private void setBusy(boolean busy) {
        first.setEnabled(!busy);
        second.setEnabled(!busy);
        compare.setEnabled(!busy);
    }

    private void render(State state) {
        status.setForeground(Theme.MUTED);
        if (state.courses.isEmpty()) {
            if (state.errorMessage.isEmpty()) {
                showMessage("Choose a pair of courses", "Enter course codes or choose courses by title.");
            }
            else {
                status.setForeground(Theme.ERROR);
                showMessage("Comparison unavailable", state.errorMessage);
            }
        }
        else {
            status.setText("Review averages are out of 5.");
            status.setToolTipText(null);
            status.setHorizontalAlignment(JLabel.LEADING);
            JPanel comparison = DashboardUi.panel(new BorderLayout(0, Theme.SM));
            comparison.add(status, BorderLayout.NORTH);
            comparison.add(ComparisonCard.columns(state.courses.get(0), firstReviews,
                    state.courses.get(1), secondReviews), BorderLayout.CENTER);
            replaceResults(comparison);
        }
    }

    private void showMessage(String title, String message) {
        JPanel card = DashboardUi.card(new BorderLayout(), Theme.LG);
        status.setText(message);
        status.setToolTipText(message);
        card.add(DashboardUi.state(title, status), BorderLayout.CENTER);
        replaceResults(card);
    }

    private void replaceResults(JPanel content) {
        results.removeAll();
        results.add(content, BorderLayout.CENTER);
        results.revalidate();
        results.repaint();
    }
}
