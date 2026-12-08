package ratemycourse.view;

import java.awt.BorderLayout;
import java.awt.GridLayout;
import java.util.Locale;
import java.util.Objects;
import java.util.OptionalDouble;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import javax.swing.text.DefaultCaret;
import ratemycourse.entity.ReviewDetails;
import ratemycourse.interfaceadapter.inspectreviews.ReviewsController;
import ratemycourse.interfaceadapter.inspectreviews.ReviewsViewModel;
import ratemycourse.interfaceadapter.inspectreviews.ReviewsViewModel.State;
import ratemycourse.interfaceadapter.inspectreviews.ReviewsViewModel.Status;
import ratemycourse.view.theme.DashboardUi;
import ratemycourse.view.theme.Theme;

/** A newest-first review page, optionally including the course's aggregate ratings. */
public final class ReviewInspector extends JPanel {
    public enum Mode { WITH_SUMMARY, LIST_ONLY }

    private final ReviewsController controller;
    private final ReviewsViewModel model;
    private final Mode mode;
    private String selectedCode;
    private int page;
    private boolean revealWhenLoaded;

    public ReviewInspector(ReviewsController controller, ReviewsViewModel model) {
        this(controller, model, Mode.WITH_SUMMARY);
    }

    public ReviewInspector(ReviewsController controller, ReviewsViewModel model, Mode mode) {
        super(new BorderLayout(0, Theme.SM));
        this.controller = controller;
        this.model = model;
        this.mode = mode;
        setOpaque(false);
        setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.LINE),
                BorderFactory.createEmptyBorder(Theme.MD, 0, 0, 0)));
        model.addListener(event -> {
            if (SwingUtilities.isEventDispatchThread()) {
                render();
            } else {
                SwingUtilities.invokeLater(this::render);
            }
        });
    }

    void select(String code) {
        if (!Objects.equals(code, selectedCode)) {
            selectedCode = code;
            revealWhenLoaded = false;
            page = 0;
            controller.select(code);
        }
    }

    public void refresh(String code) {
        if (code != null && code.equals(selectedCode)) {
            page = 0;
            controller.select(code);
        }
    }

    void reveal() {
        revealWhenLoaded = model.getState().status == Status.LOADING;
        SwingUtilities.invokeLater(() -> scrollRectToVisible(new java.awt.Rectangle(0, 0, getWidth(), getHeight())));
    }

    private void render() {
        State state = model.getState();
        removeAll();
        JPanel header = DashboardUi.panel(new BorderLayout(Theme.SM, 0));
        header.add(DashboardUi.section("Student reviews"), BorderLayout.WEST);
        JLabel status = DashboardUi.text(state.message, Theme.ACTION, state.status == Status.UNAVAILABLE ? Theme.ERROR : Theme.BLUE);
        status.getAccessibleContext().setAccessibleName("Course review status");
        if (state.status == Status.UNAVAILABLE) {
            JTextArea message = DashboardUi.readingArea("Review storage error");
            ((DefaultCaret) message.getCaret()).setUpdatePolicy(DefaultCaret.NEVER_UPDATE);
            message.setText(state.message);
            message.setForeground(Theme.ERROR);
            add(message, BorderLayout.CENTER);
            JButton retry = DashboardUi.secondary("Retry reviews");
            retry.addActionListener(event -> refresh(selectedCode));
            header.add(retry, BorderLayout.EAST);
        } else if (mode == Mode.WITH_SUMMARY || state.status != Status.LOADED) {
            status.setHorizontalAlignment(JLabel.TRAILING);
            header.add(status, BorderLayout.CENTER);
        }
        add(header, BorderLayout.NORTH);
        if (mode == Mode.WITH_SUMMARY && (state.status == Status.LOADED || state.status == Status.EMPTY)) {
            JPanel metrics = DashboardUi.panel(new GridLayout(0, 1));
            ComparisonCard.metric(metrics, "Enjoyment", average(state.summary.enjoyment));
            ComparisonCard.metric(metrics, "Difficulty", average(state.summary.difficulty));
            ComparisonCard.metric(metrics, "Workload", average(state.summary.workload));
            add(metrics, BorderLayout.CENTER);
            if (state.reviews.isEmpty()) {
                add(DashboardUi.text("0 reviews", Theme.LABEL, Theme.MUTED), BorderLayout.SOUTH);
            }
        }
        if (state.status == Status.LOADED) {
            add(reviewPage(state), mode == Mode.LIST_ONLY ? BorderLayout.CENTER : BorderLayout.SOUTH);
        }
        revalidate();
        repaint();
        if (revealWhenLoaded && state.status != Status.LOADING) {
            reveal();
        }
    }

    private JPanel reviewPage(State state) {
        page = Math.min(page, state.reviews.size() - 1);
        ReviewDetails review = state.reviews.get(page);
        JPanel card = DashboardUi.card(new BorderLayout(0, Theme.XS), Theme.SM);
        String author = review.profileId == null || review.profileId.isBlank() ? "Anonymous" : review.profileId;
        JTextArea content = DashboardUi.readingArea("Individual course review");
        // Populating a read-only page must not scroll its enclosing course past the title.
        ((DefaultCaret) content.getCaret()).setUpdatePolicy(DefaultCaret.NEVER_UPDATE);
        String ratings = "Enjoyment " + review.ratings.enjoyment + "   ·   Difficulty " + review.ratings.difficulty
                + "   ·   Workload " + review.ratings.workload;
        content.setText(author + "   ·   " + review.term + "\n" + ratings + "\n\n"
                + (review.comment.isBlank() ? "No written comment." : review.comment));
        content.setCaretPosition(0);
        card.add(content, BorderLayout.CENTER);
        JPanel navigation = DashboardUi.panel(new BorderLayout());
        navigation.add(DashboardUi.text((page + 1) + " of " + state.reviews.size(), Theme.LABEL, Theme.MUTED), BorderLayout.WEST);
        JButton previous = DashboardUi.secondary("Newer");
        JButton next = DashboardUi.secondary("Older");
        previous.setEnabled(page > 0);
        next.setEnabled(page + 1 < state.reviews.size());
        previous.addActionListener(event -> changePage(-1));
        next.addActionListener(event -> changePage(1));
        navigation.add(DashboardUi.actions(previous, next), BorderLayout.EAST);
        card.add(navigation, BorderLayout.SOUTH);
        return card;
    }

    private void changePage(int delta) {
        page += delta;
        render();
    }

    private static String average(OptionalDouble value) {
        return value.isPresent() ? String.format(Locale.ROOT, "%.2f", value.getAsDouble()) : "N/A";
    }
}
