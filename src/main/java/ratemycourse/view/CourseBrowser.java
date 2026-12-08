package ratemycourse.view;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Dimension;
import java.awt.GridBagLayout;
import java.awt.event.HierarchyEvent;
import java.beans.PropertyChangeListener;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import ratemycourse.interfaceadapter.search.SearchController;
import ratemycourse.interfaceadapter.search.SearchViewModel;
import ratemycourse.interfaceadapter.search.SearchViewModel.Row;
import ratemycourse.interfaceadapter.search.SearchViewModel.State;
import ratemycourse.view.theme.CourseListRenderer;
import ratemycourse.view.theme.DashboardUi;
import ratemycourse.view.theme.OfficialListings;
import ratemycourse.view.theme.Theme;

/** Swing adapter: invokes the controller in a worker and renders presenter-owned display state. */
public final class CourseBrowser extends JPanel {
    private final SearchController controller;
    private final SearchViewModel viewModel;
    private final JTextField query = DashboardUi.searchField(16);
    private final JTextField subject = DashboardUi.input(6);
    private final JComboBox<String> year = DashboardUi.dropdown("All levels", "1", "2", "3", "4");
    private final JButton search = DashboardUi.primary("Search");
    private final JButton retry = DashboardUi.secondary("Retry");
    private final JButton previous = DashboardUi.secondary("Previous");
    private final JButton next = DashboardUi.secondary("Next");
    private final JButton save = DashboardUi.primary("Save course");
    private final JLabel status = DashboardUi.status("Search status");
    private final JLabel pageNumber = DashboardUi.text("", Theme.LABEL, Theme.MUTED);
    private final DefaultListModel<Row> listModel = new DefaultListModel<>();
    private final JList<Row> results = new JList<>(listModel);
    private final CardLayout resultLayout = new CardLayout();
    private final JPanel resultBody = DashboardUi.panel(resultLayout);
    private final CardLayout inspectorLayout = new CardLayout();
    private final JPanel inspector = DashboardUi.panel(inspectorLayout);
    private final JLabel selectedCode = DashboardUi.text("", Theme.SECTION, Theme.BLUE);
    private final JTextArea selectedTitle = DashboardUi.readingArea("Selected course title");
    private final JTextArea details = DashboardUi.readingArea("Selected course metadata");
    private final OfficialListings listings = new OfficialListings();
    private final PropertyChangeListener listener = event -> SwingUtilities.invokeLater(this::renderLatestState);
    private final CourseInspectorActions shortcuts;
    private final ReviewInspector reviews;
    private final JButton clear = DashboardUi.secondary("Clear filters");
    private final JLabel activeFilters = DashboardUi.status("Applied search filters");
    private String pendingSelection;
    private State renderedState;
    private boolean busy;
    private Runnable retryAction;

    public CourseBrowser(SearchController controller, SearchViewModel viewModel, String catalogueLabel) {
        this(controller, viewModel, catalogueLabel, null);
    }

    public CourseBrowser(SearchController controller, SearchViewModel viewModel, String catalogueLabel,
            Consumer<String> saveCourse) {
        this(controller, viewModel, catalogueLabel, saveCourse, null, null);
    }

    public CourseBrowser(SearchController controller, SearchViewModel viewModel, String catalogueLabel,
            Consumer<String> saveCourse, CourseInspectorActions shortcuts, ReviewInspector reviews) {
        super(new BorderLayout(0, Theme.MD));
        this.shortcuts = shortcuts;
        this.reviews = reviews;
        this.controller = controller;
        this.viewModel = viewModel;
        DashboardUi.page(this);
        save.setVisible(saveCourse != null);
        save.setEnabled(false);
        save.addActionListener(event -> {
            Row course = results.getSelectedValue();
            if (course != null && saveCourse != null) {
                saveCourse.accept(course.code);
            }
        });

        JPanel heading = DashboardUi.panel(new BorderLayout(0, Theme.MD));
        heading.add(DashboardUi.heading("Find courses", "Catalogue  ·  " + catalogueLabel), BorderLayout.NORTH);
        JPanel filters = DashboardUi.card(new GridBagLayout(), Theme.MD);
        DashboardUi.formItem(filters, DashboardUi.field("Course code or title (try title:mat)", query), 0, 3);
        DashboardUi.formItem(filters, DashboardUi.field("Optional subject", subject), 1, 1);
        DashboardUi.formItem(filters, DashboardUi.field("Optional level", year), 2, 0);
        DashboardUi.formItem(filters, clear, 3, 0);
        DashboardUi.formItem(filters, search, 4, 0);
        clear.addActionListener(event -> {
            subject.setText("");
            year.setSelectedIndex(0);
            submit();
        });
        heading.add(filters, BorderLayout.CENTER);
        add(heading, BorderLayout.NORTH);

        add(DashboardUi.split(resultCard(), informationCard(), 0.46), BorderLayout.CENTER);

        search.addActionListener(event -> submit());
        query.addActionListener(event -> submit());
        subject.addActionListener(event -> submit());
        retry.addActionListener(event -> load(retryAction));
        previous.addActionListener(event -> page(renderedState.page - 1));
        next.addActionListener(event -> page(renderedState.page + 1));
        addHierarchyListener(event -> {
            if ((event.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) != 0 && getRootPane() != null) {
                if (isShowing()) {
                    getRootPane().setDefaultButton(search);
                }
                else if (getRootPane().getDefaultButton() == search) {
                    getRootPane().setDefaultButton(null);
                }
            }
        });
    }

    private JPanel resultCard() {
        JPanel card = DashboardUi.card(new BorderLayout(0, Theme.SM), Theme.LG);
        card.setMinimumSize(new Dimension(270, 0));
        card.setPreferredSize(new Dimension(400, 320));
        JPanel header = DashboardUi.panel(new BorderLayout(0, Theme.XS));
        header.add(DashboardUi.section("Course results"), BorderLayout.NORTH);
        header.add(status, BorderLayout.CENTER);
        header.add(activeFilters, BorderLayout.SOUTH);
        card.add(header, BorderLayout.NORTH);
        results.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        results.setCellRenderer(new CourseListRenderer<>(row -> row.code, row -> row.title));
        results.setBackground(Theme.PAPER);
        results.getAccessibleContext().setAccessibleName("Matching courses");
        results.addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting()) {
                inspectSelection();
            }
        });
        resultBody.add(DashboardUi.scroll(results), "list");
        resultBody.add(DashboardUi.state("Searching the catalogue…", "Results will appear here."), "loading");
        resultBody.add(DashboardUi.state("No courses on this page", "Adjust your filters or return to a previous page."), "empty");
        JPanel failure = DashboardUi.panel(new BorderLayout());
        failure.add(DashboardUi.state("Search unavailable", "Retry to repeat this request."), BorderLayout.CENTER);
        retry.setVisible(false);
        failure.add(DashboardUi.actions(retry), BorderLayout.SOUTH);
        resultBody.add(failure, "error");
        card.add(resultBody, BorderLayout.CENTER);

        JPanel pages = DashboardUi.panel(new BorderLayout(Theme.SM, 0));
        pages.add(pageNumber, BorderLayout.WEST);
        pages.add(DashboardUi.actions(previous, next), BorderLayout.EAST);
        card.add(pages, BorderLayout.SOUTH);
        return card;
    }

    private JPanel informationCard() {
        JPanel card = DashboardUi.card(new BorderLayout(0, Theme.MD), Theme.LG);
        card.setMinimumSize(new Dimension(300, 0));
        card.setPreferredSize(new Dimension(450, 320));
        card.add(DashboardUi.section("Course information"), BorderLayout.NORTH);
        JPanel selection = new CourseInspectorBody();
        JPanel identity = DashboardUi.panel(new BorderLayout(0, Theme.XS));
        selectedTitle.setFont(Theme.TITLE.deriveFont(24f));
        identity.add(selectedCode, BorderLayout.NORTH);
        identity.add(selectedTitle, BorderLayout.CENTER);
        identity.add(listings, BorderLayout.SOUTH);
        selection.add(identity, BorderLayout.NORTH);
        selection.add(details, BorderLayout.CENTER);
        if (reviews != null) {
            selection.add(reviews, BorderLayout.SOUTH);
        }
        inspector.add(DashboardUi.state("Select a course", "Choose a result to see its official information."), "empty");
        inspector.add(DashboardUi.scroll(selection), "selection");
        card.add(inspector, BorderLayout.CENTER);
        card.add(shortcuts == null ? DashboardUi.adaptiveActions(save) : shortcuts.withPrimary(save), BorderLayout.SOUTH);
        return card;
    }

    private void inspectSelection() {
        Row course = results.getSelectedValue();
        selectedCode.setText(course == null ? "" : course.code);
        selectedTitle.setText(course == null ? "" : course.title);
        selectedTitle.setCaretPosition(0);
        listings.setListings(course == null ? "" : course.code, course == null ? List.of() : course.calendarLinks);
        details.setText(course == null ? "" : course.metadata);
        details.setCaretPosition(0);
        inspectorLayout.show(inspector, course == null ? "empty" : "selection");
        if (reviews != null) {
            reviews.select(course == null ? null : course.code);
        }
        if (shortcuts != null) {
            shortcuts.select(course == null || busy ? null : course.code);
        }
        save.setEnabled(!busy && course != null);
    }

    @Override
    public void addNotify() {
        super.addNotify();
        viewModel.addListener(listener);
        renderLatestState();
        if (retryAction == null) {
            submit();
        }
    }

    @Override
    public void removeNotify() {
        viewModel.removeListener(listener);
        super.removeNotify();
    }

    /** Explicitly opening a submitted course either reuses the current selection or starts a fresh exact search. */
    public void openCourse(String code) {
        if (!busy && selectRow(code)) {
            revealReviews();
            return;
        }
        pendingSelection = code;
        if (!busy) {
            searchPendingCourse();
        }
    }

    private void revealReviews() {
        if (reviews != null) {
            reviews.reveal();
        }
    }

    private boolean selectRow(String code) {
        for (int index = 0; index < listModel.size(); index++) {
            if (listModel.get(index).code.equals(code)) {
                results.setSelectedIndex(index);
                results.ensureIndexIsVisible(index);
                return true;
            }
        }
        return false;
    }

    private void searchPendingCourse() {
        query.setText(pendingSelection);
        subject.setText("");
        year.setSelectedIndex(0);
        submit();
    }

    private void submit() {
        String text = query.getText();
        String prefix = subject.getText();
        int level = year.getSelectedIndex();
        String subjectLabel = prefix.isBlank() ? "All subjects" : "Subject " + prefix.strip().toUpperCase(java.util.Locale.ROOT);
        activeFilters.setText(subjectLabel + "   ·   " + (level == 0 ? "All levels" : "Level " + level));
        load(() -> controller.search(text, prefix, level));
    }

    private void page(int page) {
        load(() -> controller.page(page));
    }

    private void load(Runnable action) {
        retryAction = action;
        setBusy(true);
        status.setText("Loading courses... The API may need a minute to wake up.");
        status.setForeground(Theme.MUTED);
        pageNumber.setText("");
        retry.setVisible(false);
        listModel.clear();
        resultLayout.show(resultBody, "loading");
        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() {
                action.run();
                return null;
            }

            @Override
            protected void done() {
                setBusy(false);
                try {
                    get();
                }
                catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    showFailure("Search was interrupted. Please retry.");
                }
                catch (ExecutionException exception) {
                    showFailure("Search could not finish. Please retry.");
                }
                if (pendingSelection != null) {
                    renderLatestState();
                    if (selectRow(pendingSelection)) {
                        revealReviews();
                        pendingSelection = null;
                    } else if (pendingSelection.equals(query.getText()) && subject.getText().isBlank() && year.getSelectedIndex() == 0) {
                        pendingSelection = null;
                    } else {
                        searchPendingCourse();
                    }
                }
            }
        }.execute();
    }

    private void renderLatestState() {
        if (isDisplayable()) {
            State state = viewModel.getState();
            if (state != renderedState) {
                render(state);
            }
        }
    }

    private void render(State state) {
        listModel.clear();
        renderedState = state;
        state.courses.forEach(listModel::addElement);
        if (!state.error.isEmpty()) {
            showFailure(state.status);
        }
        else {
            status.setText(state.status);
            status.setToolTipText(state.status);
            status.setForeground(Theme.MUTED);
            retry.setVisible(false);
            pageNumber.setText("Page " + state.page);
            resultLayout.show(resultBody, state.courses.isEmpty() ? "empty" : "list");
            updatePageButtons();
        }
    }

    private void showFailure(String message) {
        status.setText(message);
        status.setToolTipText(message);
        status.setForeground(Theme.ERROR);
        pageNumber.setText("");
        resultLayout.show(resultBody, "error");
        retry.setVisible(true);
        previous.setEnabled(false);
        next.setEnabled(false);
    }

    private void setBusy(boolean busy) {
        this.busy = busy;
        clear.setEnabled(!busy);
        search.setEnabled(!busy);
        query.setEnabled(!busy);
        subject.setEnabled(!busy);
        year.setEnabled(!busy);
        retry.setEnabled(!busy);
        inspectSelection();
        updatePageButtons();
    }

    private void updatePageButtons() {
        boolean ready = !busy && renderedState != null && renderedState.error.isEmpty();
        previous.setEnabled(ready && renderedState.page > 1);
        next.setEnabled(ready && renderedState.hasNext);
    }
}
