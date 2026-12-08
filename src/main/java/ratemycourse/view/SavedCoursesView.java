package ratemycourse.view;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Dimension;
import java.awt.GridBagLayout;
import java.beans.PropertyChangeListener;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.ExecutionException;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import ratemycourse.interfaceadapter.savedcourses.SavedCoursesController;
import ratemycourse.interfaceadapter.savedcourses.SavedCoursesViewModel.Row;
import ratemycourse.interfaceadapter.savedcourses.SavedCoursesViewModel.State;
import ratemycourse.interfaceadapter.savedcourses.SavedCoursesViewModel;
import ratemycourse.usecase.gateway.DataAccessException;
import ratemycourse.usecase.search.CourseSelection;
import ratemycourse.view.theme.CourseListRenderer;
import ratemycourse.view.theme.DashboardUi;
import ratemycourse.view.theme.OfficialListings;
import ratemycourse.view.theme.Theme;

/** Shared UC4 card. All controller operations run off the EDT; only display values reach Swing. */
public final class SavedCoursesView extends JPanel {
    private final SavedCoursesController controller;
    private final SavedCoursesViewModel model;
    private final Deque<PendingSave> pendingSaves = new ArrayDeque<>();
    private final JTextField courseCode = DashboardUi.input(12);
    private final JButton save = DashboardUi.primary("Save course");
    private final JButton refresh = DashboardUi.secondary("Refresh");
    private final JButton remove = DashboardUi.destructive("Remove course");
    private final JLabel status = DashboardUi.status("Saved courses status");
    private final JLabel profileLabel = DashboardUi.text("", Theme.ACTION, Theme.PAPER);
    private final DefaultListModel<Row> rows = new DefaultListModel<>();
    private final JList<Row> courses = new JList<>(rows);
    private final CardLayout listLayout = new CardLayout();
    private final JPanel listBody = DashboardUi.panel(listLayout);
    private final CardLayout inspectorLayout = new CardLayout();
    private final JPanel inspector = DashboardUi.panel(inspectorLayout);
    private final JLabel selectedCode = DashboardUi.text("", Theme.SECTION, Theme.BLUE);
    private final JTextArea title = DashboardUi.readingArea("Saved course title");
    private final JTextArea details = DashboardUi.readingArea("Saved course information");
    private final OfficialListings listings = new OfficialListings();
    private final PropertyChangeListener listener = event -> {
        if (SwingUtilities.isEventDispatchThread()) {
            render();
        } else {
            SwingUtilities.invokeLater(this::render);
        }
    };
    private final CoursePicker picker;
    private final ReviewInspector reviews;
    private final CourseInspectorActions shortcuts;
    private State rendered;
    private boolean busy;
    private boolean refreshRequested;

    public SavedCoursesView(SavedCoursesController controller, SavedCoursesViewModel model, String profileId) {
        this(controller, model, profileId, null, null, null);
    }

    public SavedCoursesView(SavedCoursesController controller, SavedCoursesViewModel model, String profileId,
            CourseSelection selection, CourseInspectorActions shortcuts, ReviewInspector reviews) {
        super(new BorderLayout(0, Theme.MD));
        this.picker = new CoursePicker(courseCode, selection);
        this.shortcuts = shortcuts;
        this.reviews = reviews;
        this.controller = controller;
        this.model = model;
        DashboardUi.page(this);
        profileLabel.setHorizontalAlignment(JLabel.TRAILING);
        profileLabel.setText("Active profile: " + profileId);
        JPanel heading = DashboardUi.panel(new BorderLayout(0, Theme.MD));
        heading.add(DashboardUi.headingWithContext("Saved courses", profileLabel), BorderLayout.NORTH);
        JPanel actions = DashboardUi.card(new GridBagLayout(), Theme.MD);
        DashboardUi.formItem(actions, DashboardUi.field("Course code or title", courseCode), 0, 1);
        DashboardUi.formItem(actions, save, 1, 0);
        heading.add(actions, BorderLayout.CENTER);
        add(heading, BorderLayout.NORTH);
        add(DashboardUi.split(listCard(), informationCard(), 0.46), BorderLayout.CENTER);
        add(status, BorderLayout.SOUTH);
        save.addActionListener(event -> saveCourse(courseCode.getText()));
        courseCode.addActionListener(event -> saveCourse(courseCode.getText()));
        refresh.addActionListener(event -> refresh());
        remove.addActionListener(event -> {
            Row selected = courses.getSelectedValue();
            if (selected != null) {
                String code = selected.code;
                String selectedProfileId = controller.getActiveProfileId();
                run("Removing saved course...", () -> controller.remove(code, selectedProfileId));
            }
        });
        render();
    }

    private JPanel listCard() {
        JPanel card = DashboardUi.card(new BorderLayout(0, Theme.MD), Theme.LG);
        card.setMinimumSize(new Dimension(270, 0));
        card.setPreferredSize(new Dimension(400, 320));
        JPanel header = DashboardUi.panel(new BorderLayout(Theme.SM, 0));
        header.add(DashboardUi.section("Your saved list"), BorderLayout.CENTER);
        header.add(refresh, BorderLayout.EAST);
        card.add(header, BorderLayout.NORTH);
        courses.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        courses.setCellRenderer(new CourseListRenderer<>(row -> row.code, row -> row.title));
        courses.setBackground(Theme.PAPER);
        courses.getAccessibleContext().setAccessibleName("Saved courses in saved order");
        courses.addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting()) {
                showSelection();
            }
        });
        listBody.add(DashboardUi.scroll(courses), "list");
        listBody.add(DashboardUi.state("No saved courses yet", "Save a course by code or from Find courses."), "empty");
        listBody.add(DashboardUi.state("Loading saved courses…", "Checking your list."), "loading");
        listBody.add(DashboardUi.state("No courses to display", "Check the message below and retry."), "error");
        card.add(listBody, BorderLayout.CENTER);
        return card;
    }

    private JPanel informationCard() {
        JPanel card = DashboardUi.card(new BorderLayout(0, Theme.MD), Theme.LG);
        card.setMinimumSize(new Dimension(300, 0));
        card.setPreferredSize(new Dimension(450, 320));
        card.add(DashboardUi.section("Course information"), BorderLayout.NORTH);
        inspector.add(DashboardUi.state("Select a saved course", "Choose a course to inspect its information."), "empty");
        JPanel selection = new CourseInspectorBody();
        JPanel identity = DashboardUi.panel(new BorderLayout(0, Theme.XS));
        title.setFont(Theme.TITLE.deriveFont(24f));
        identity.add(selectedCode, BorderLayout.NORTH);
        identity.add(title, BorderLayout.CENTER);
        identity.add(listings, BorderLayout.SOUTH);
        selection.add(identity, BorderLayout.NORTH);
        selection.add(details, BorderLayout.CENTER);
        if (reviews != null) {
            selection.add(reviews, BorderLayout.SOUTH);
        }
        inspector.add(DashboardUi.scroll(selection), "selection");
        card.add(inspector, BorderLayout.CENTER);
        card.add(shortcuts == null ? DashboardUi.adaptiveActions(remove) : shortcuts.withPrimary(remove), BorderLayout.SOUTH);
        return card;
    }

    @Override
    public void addNotify() {
        super.addNotify();
        model.addListener(listener);
        render();
    }

    @Override
    public void removeNotify() {
        model.removeListener(listener);
        super.removeNotify();
    }

    /** Called by navigation as well as Refresh. A running request already owns the latest list update. */
    public void refresh() {
        String profileId = controller.getActiveProfileId();
        run("Loading saved courses...", () -> controller.load(profileId));
    }

    /** Entry point shared with UC1's selected-course action. */
    public void saveCourse(String code) {
        saveCourse(code, controller.getActiveProfileId());
    }

    private void saveCourse(String code, String profileId) {
        if (busy) {
            pendingSaves.addLast(new PendingSave(code, profileId));
            return;
        }
        if (profileId.equals(controller.getActiveProfileId())) {
            courseCode.setText(code);
        }
        picker.dismiss();
        run("Saving course...", () -> {
            try {
                controller.save(picker.resolve(code), profileId);
            } catch (DataAccessException exception) {
                model.selectionError(profileId, exception.getMessage());
                return;
            }
            if (model.getState().error.isEmpty()) {
                controller.load(profileId);
            }
        });
    }

    private void run(String message, Runnable action) {
        if (busy) {
            refreshRequested = true;
            return;
        }
        busy = true;
        status.setText(message);
        status.setToolTipText(message);
        status.setForeground(Theme.BLUE);
        if (rows.isEmpty()) {
            listLayout.show(listBody, "loading");
        }
        updateButtons();
        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() {
                action.run();
                return null;
            }

            @Override
            protected void done() {
                try {
                    get();
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    controller.reportUnexpectedFailure();
                } catch (ExecutionException exception) {
                    controller.reportUnexpectedFailure();
                } finally {
                    busy = false;
                    render();
                    if (refreshRequested) {
                        refreshRequested = false;
                        refresh();
                        return;
                    }
                    if (!pendingSaves.isEmpty()) {
                        PendingSave pending = pendingSaves.removeFirst();
                        saveCourse(pending.code, pending.profileId);
                    }
                }
            }
        }.execute();
    }

    private void render() {
        State state = model.getState();
        boolean switched = rendered == null || !rendered.profileId.equals(state.profileId);
        if (switched) {
            courseCode.setText("");
            rows.clear();
            showSelection();
            profileLabel.setText("Active profile: " + state.profileId);
            profileLabel.setToolTipText(profileLabel.getText());
        }
        if (busy) {
            if (switched) {
                rendered = state;
                status.setText(state.message);
                status.setToolTipText(state.message);
                listLayout.show(listBody, "loading");
            }
            return;
        }
        if (state != rendered) {
            Row previous = courses.getSelectedValue();
            rows.clear();
            for (Row row : state.courses) {
                rows.addElement(row);
                if (previous != null && previous.code.equals(row.code)) {
                    courses.setSelectedIndex(rows.size() - 1);
                }
            }
            rendered = state;
        }
        String display = "list";
        if (rows.isEmpty()) {
            display = state.error.isEmpty() ? "empty" : "error";
            if (state.error.isEmpty() && model.isProfileSwitchPending()) {
                display = "loading";
            }
        }
        listLayout.show(listBody, display);
        status.setText(state.message);
        status.setToolTipText(state.message);
        status.setForeground(state.error.isEmpty() ? Theme.MUTED : Theme.ERROR);
        showSelection();
    }

    private void showSelection() {
        Row row = courses.getSelectedValue();
        selectedCode.setText(row == null ? "" : row.code);
        title.setText(row == null ? "" : row.title);
        title.setCaretPosition(0);
        details.setText(row == null ? "" : row.metadata);
        details.setCaretPosition(0);
        listings.setListings(row == null ? "" : row.code, row == null ? List.of() : row.calendarLinks);
        inspectorLayout.show(inspector, row == null ? "empty" : "selection");
        if (reviews != null) {
            reviews.select(row == null ? null : row.code);
        }
        updateButtons();
    }

    private void updateButtons() {
        save.setEnabled(!busy);
        refresh.setEnabled(!busy);
        courseCode.setEnabled(!busy);
        Row row = courses.getSelectedValue();
        remove.setEnabled(!busy && row != null);
        if (shortcuts != null) {
            shortcuts.select(!busy && row != null && row.available ? row.code : null);
        }
    }

    private static final class PendingSave {
        private final String code;
        private final String profileId;

        private PendingSave(String code, String profileId) {
            this.code = code;
            this.profileId = profileId;
        }
    }
}
