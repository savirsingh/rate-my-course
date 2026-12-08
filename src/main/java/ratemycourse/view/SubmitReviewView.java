package ratemycourse.view;

import java.awt.BorderLayout;
import java.awt.GridLayout;
import java.beans.PropertyChangeListener;
import java.time.Year;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import ratemycourse.interfaceadapter.submitreview.SubmitReviewController;
import ratemycourse.interfaceadapter.submitreview.SubmitReviewViewModel.State;
import ratemycourse.interfaceadapter.submitreview.SubmitReviewViewModel;
import ratemycourse.usecase.gateway.DataAccessException;
import ratemycourse.usecase.search.CourseSelection;
import ratemycourse.view.theme.DashboardUi;
import ratemycourse.view.theme.Theme;

/** Swing form for submitting a course review through the UC2 controller. */
public final class SubmitReviewView extends JPanel {
    private final SubmitReviewController controller;
    private final SubmitReviewViewModel viewModel;
    private final JTextField courseCode = DashboardUi.input(12);
    private final JComboBox<String> semester = DashboardUi.dropdown("Semester", "Fall", "Winter", "Summer");
    private final JComboBox<String> year = DashboardUi.dropdown("Year");
    private final CoursePicker picker;
    private final JButton viewReviews = DashboardUi.secondary("View course reviews");
    private Consumer<String> openReviews;
    private final JComboBox<String> enjoyment = ratings();
    private final JComboBox<String> difficulty = ratings();
    private final JComboBox<String> workload = ratings();
    private final JTextArea comment = new JTextArea(5, 30);
    private final JLabel status = DashboardUi.status("Submission status");
    private final JButton submit = DashboardUi.primary("Submit review");
    private final JLabel reviewer = DashboardUi.text("", Theme.ACTION, Theme.PAPER);
    private String submittedBy;
    private final PropertyChangeListener listener = event -> SwingUtilities.invokeLater(
            () -> render((State) event.getNewValue()));

    public SubmitReviewView(SubmitReviewController controller, SubmitReviewViewModel viewModel) {
        this(controller, viewModel, null);
    }

    public SubmitReviewView(SubmitReviewController controller, SubmitReviewViewModel viewModel,
            CourseSelection selection) {
        super(new BorderLayout(0, Theme.MD));
        picker = new CoursePicker(courseCode, selection);
        int currentYear = Year.now().getValue();
        for (int value = currentYear; value >= currentYear - 20; value--) {
            year.addItem(Integer.toString(value));
        }
        semester.setName("semester");
        year.setName("year");
        this.controller = controller;
        this.viewModel = viewModel;
        DashboardUi.page(this);
        reviewer.setHorizontalAlignment(JLabel.TRAILING);
        add(DashboardUi.headingWithContext("Submit review", reviewer), BorderLayout.NORTH);

        JPanel form = DashboardUi.panel(new BorderLayout(0, Theme.MD));
        JPanel top = DashboardUi.panel(new GridLayout(1, 2, Theme.MD, 0));
        JPanel course = DashboardUi.card(new BorderLayout(0, Theme.MD), Theme.LG);
        course.add(DashboardUi.section("Course and term"), BorderLayout.NORTH);
        JPanel courseFields = DashboardUi.panel(new BorderLayout(0, Theme.SM));
        courseFields.add(DashboardUi.field("Course code or title", courseCode), BorderLayout.NORTH);
        JPanel term = DashboardUi.panel(new GridLayout(1, 2, Theme.SM, 0));
        term.add(DashboardUi.field("Semester", semester));
        term.add(DashboardUi.field("Year", year));
        courseFields.add(DashboardUi.field("When did you take this course?", term), BorderLayout.CENTER);
        course.add(courseFields, BorderLayout.SOUTH);
        top.add(course);
        JPanel ratings = DashboardUi.card(new BorderLayout(0, Theme.MD), Theme.LG);
        JPanel scale = DashboardUi.panel(new BorderLayout());
        scale.add(DashboardUi.section("Your ratings"), BorderLayout.WEST);
        scale.add(DashboardUi.actions(DashboardUi.text("1 = low   ·   5 = high", Theme.SMALL, Theme.MUTED)),
                BorderLayout.EAST);
        ratings.add(scale, BorderLayout.NORTH);
        JPanel choices = DashboardUi.panel(new GridLayout(1, 3, Theme.MD, 0));
        choices.add(DashboardUi.field("Enjoyment", enjoyment));
        choices.add(DashboardUi.field("Difficulty", difficulty));
        choices.add(DashboardUi.field("Workload", workload));
        ratings.add(choices, BorderLayout.SOUTH);
        top.add(ratings);
        form.add(top, BorderLayout.NORTH);

        JPanel notes = DashboardUi.card(new BorderLayout(0, Theme.MD), Theme.LG);
        JLabel commentLabel = DashboardUi.section("Comment (optional)");
        commentLabel.setLabelFor(comment);
        notes.add(commentLabel, BorderLayout.NORTH);
        comment.setFont(Theme.BODY);
        comment.setForeground(Theme.INK);
        comment.setLineWrap(true);
        comment.setWrapStyleWord(true);
        comment.setMargin(new java.awt.Insets(Theme.MD, Theme.MD, Theme.MD, Theme.MD));
        JScrollPane scroll = DashboardUi.scroll(comment);
        scroll.setBorder(BorderFactory.createLineBorder(Theme.FIELD_EDGE));
        notes.add(scroll, BorderLayout.CENTER);
        form.add(notes, BorderLayout.CENTER);
        add(form, BorderLayout.CENTER);

        JPanel footer = DashboardUi.card(new BorderLayout(Theme.MD, 0), Theme.MD);
        footer.add(status, BorderLayout.CENTER);
        footer.add(DashboardUi.actions(viewReviews, submit), BorderLayout.EAST);
        viewReviews.addActionListener(event -> openReviews.accept(viewModel.getState().courseCode));
        add(footer, BorderLayout.SOUTH);
        submit.addActionListener(event -> submitReview());
        profileChanged();
    }

    private static JComboBox<String> ratings() {
        return DashboardUi.dropdown("Select", "1", "2", "3", "4", "5");
    }

    public void onViewReviews(Consumer<String> action) {
        openReviews = action;
    }

    public void startFrom(String code) {
        courseCode.setText(code);
        viewModel.reset();
        SwingUtilities.invokeLater(semester::requestFocusInWindow);
    }

    public void profileChanged() {
        reviewer.setText("Reviewer: " + controller.getActiveProfileId());
        reviewer.setToolTipText(reviewer.getText());
        render(viewModel.getState());
    }

    @Override
    public void addNotify() {
        super.addNotify();
        viewModel.addListener(listener);
        render(viewModel.getState());
    }

    @Override
    public void removeNotify() {
        viewModel.removeListener(listener);
        super.removeNotify();
    }

    private void submitReview() {
        picker.dismiss();
        String code = courseCode.getText();
        String selectedTerm = semester.getSelectedIndex() > 0 && year.getSelectedIndex() > 0
                ? selected(semester) + " " + selected(year) : "";
        String enjoymentValue = selected(enjoyment);
        String difficultyValue = selected(difficulty);
        String workloadValue = selected(workload);
        String commentValue = comment.getText();
        String authorId = controller.getActiveProfileId();
        submittedBy = authorId;
        submit.setEnabled(false);
        controller.submissionStarted();
        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() {
                try {
                    controller.submit(picker.resolve(code), selectedTerm, enjoymentValue, difficultyValue, workloadValue, commentValue,
                            authorId);
                } catch (DataAccessException exception) {
                    viewModel.selectionError(exception.getMessage());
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
                    controller.reportUnexpectedFailure();
                }
                catch (java.util.concurrent.ExecutionException exception) {
                    controller.reportUnexpectedFailure();
                }
                finally {
                    submit.setEnabled(true);
                }
            }
        }.execute();
    }

    private static String selected(JComboBox<String> rating) {
        Object value = rating.getSelectedItem();
        return value == null ? "" : value.toString();
    }

    private void render(State state) {
        viewReviews.setVisible(state.success && openReviews != null);
        String message = state.message;
        if (submittedBy != null && !submittedBy.equals(controller.getActiveProfileId())) {
            message = submittedBy + " · " + message;
        }
        status.setText(message);
        status.setToolTipText(message);
        switch (state.feedback) {
            case SUCCESS:
                status.setForeground(Theme.SUCCESS);
                break;
            case WARNING:
                status.setForeground(Theme.WARNING);
                break;
            case ERROR:
                status.setForeground(Theme.ERROR);
                break;
            case SUBMITTING:
                status.setForeground(Theme.BLUE);
                break;
            default:
                status.setForeground(Theme.MUTED);
        }
    }
}
