package ratemycourse.view;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.FlowLayout;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.KeyEvent;
import java.util.EnumMap;
import java.util.concurrent.ExecutionException;
import javax.swing.SwingWorker;
import ratemycourse.entity.ProfileDirectory;
import ratemycourse.usecase.gateway.DataAccessException;
import ratemycourse.usecase.profile.SelectProfile;
import javax.swing.BorderFactory;
import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JToggleButton;
import javax.swing.plaf.basic.BasicToggleButtonUI;
import ratemycourse.interfaceadapter.ViewManagerModel.Screen;
import ratemycourse.interfaceadapter.ViewManagerModel;
import ratemycourse.profile.ActiveProfile;
import ratemycourse.view.theme.DashboardUi;
import ratemycourse.view.theme.Theme;

/** Owns the navigation bar and one persistent card per registered use-case view. */
public final class ViewManager extends JPanel {
    private final CardLayout layout = new CardLayout();
    private final JPanel cards = new JPanel(layout);
    private final JPanel navigation = DashboardUi.panel(new FlowLayout(FlowLayout.LEADING, 0, 0));
    private final ButtonGroup group = new ButtonGroup();
    private final EnumMap<Screen, JToggleButton> buttons = new EnumMap<>(Screen.class);
    private final ViewManagerModel model;
    private final ActiveProfile activeProfile;
    private final JComboBox<String> profileSelector = DashboardUi.dropdown();
    private final JLabel identity = DashboardUi.text("", Theme.ACTION, Theme.NAVY);

    private final JButton useProfile = DashboardUi.secondary("Use profile");
    private final JLabel profileMessage = DashboardUi.text("", Theme.LABEL, Theme.WARNING);
    private final SelectProfile profiles;

    public ViewManager(ViewManagerModel model) {
        this(model, new ActiveProfile("demo-profile"));
    }

    public ViewManager(ViewManagerModel model, ActiveProfile activeProfile) {
        this(model, activeProfile, "");
    }

    public ViewManager(ViewManagerModel model, ActiveProfile activeProfile, String reviewIndicator) {
        this(model, activeProfile, reviewIndicator, SelectProfile.IN_MEMORY, "");
    }

    public ViewManager(ViewManagerModel model, ActiveProfile activeProfile, String reviewIndicator,
            SelectProfile profiles, String startupMessage) {
        super(new BorderLayout());
        this.profiles = profiles;
        this.model = model;
        this.activeProfile = activeProfile;
        JPanel shell = new JPanel(new BorderLayout(0, Theme.XS));
        shell.setBackground(Theme.PAPER);
        shell.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.LINE),
                BorderFactory.createEmptyBorder(Theme.SM, Theme.XL, 0, Theme.XL)));
        JPanel bar = DashboardUi.panel(new BorderLayout(Theme.LG, 0));
        JPanel brand = DashboardUi.panel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        brand.add(DashboardUi.text("Rate My Course", Theme.SECTION, Theme.NAVY));
        if (!reviewIndicator.isEmpty()) {
            JLabel source = DashboardUi.text(reviewIndicator, Theme.LABEL, Theme.WARNING);
            source.setBorder(BorderFactory.createEmptyBorder(0, Theme.LG, 0, 0));
            brand.add(source);
        }
        bar.add(brand, BorderLayout.WEST);
        identity.setHorizontalAlignment(JLabel.TRAILING);
        bar.add(identity, BorderLayout.CENTER);
        JPanel profile = DashboardUi.panel(new FlowLayout(FlowLayout.TRAILING, Theme.SM, 0));
        JLabel profileLabel = DashboardUi.text("Profile", Theme.LABEL, Theme.MUTED);
        profileLabel.setLabelFor(profileSelector);
        profile.add(profileLabel);
        profileSelector.setEditable(true);
        profileSelector.setPrototypeDisplayValue("Alex Morgan");
        profileSelector.setToolTipText("Choose an existing profile or enter a new name");
        profileSelector.getEditor().getEditorComponent().setFont(Theme.BODY);
        refreshProfiles();
        profile.add(profileSelector);
        useProfile.addActionListener(event -> useSelectedProfile());
        profile.add(useProfile);
        bar.add(profile, BorderLayout.EAST);
        shell.add(bar, BorderLayout.NORTH);
        shell.add(profileMessage, BorderLayout.CENTER);
        showProfileMessage(startupMessage);
        shell.add(navigation, BorderLayout.SOUTH);
        add(shell, BorderLayout.NORTH);
        add(cards, BorderLayout.CENTER);
        activeProfile.addListener(event -> refreshProfiles());
        model.addListener(event -> showActive());
    }

    private void useSelectedProfile() {
        Object selected = profileSelector.getEditor().getItem();
        if (selected == null || selected.toString().isBlank()) {
            return;
        }
        String name = selected.toString();
        setSwitching(true);
        ProfileDirectory previous = activeProfile.snapshot();
        new SwingWorker<ProfileDirectory, Void>() {
            @Override
            protected ProfileDirectory doInBackground() throws DataAccessException {
                return profiles.select(previous, name);
            }

            @Override
            protected void done() {
                try {
                    activeProfile.apply(get());
                    showProfileMessage("");
                } catch (ExecutionException ex) {
                    Throwable cause = ex.getCause();
                    showProfileMessage(cause instanceof DataAccessException || cause instanceof IllegalArgumentException
                            ? cause.getMessage() : "Profile selection failed. Please try again.");
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    showProfileMessage("Profile selection was interrupted.");
                } finally {
                    refreshProfiles();
                    setSwitching(false);
                }
            }
        }.execute();
    }

    private void setSwitching(boolean busy) {
        useProfile.setEnabled(!busy);
        profileSelector.setEnabled(!busy);
        if (busy) {
            showProfileMessage("Switching profile…");
        }
        cards.setVisible(!busy);
    }

    private void showProfileMessage(String message) {
        profileMessage.setText(message);
        profileMessage.setVisible(!message.isEmpty());
    }

    private void refreshProfiles() {
        String current = activeProfile.getId();
        identity.setText("Active profile: " + current);
        identity.setToolTipText(identity.getText());
        profileSelector.removeAllItems();
        activeProfile.getProfiles().stream().sorted().forEach(profileSelector::addItem);
        profileSelector.setSelectedItem(current);
    }

    public void addView(Screen screen, JPanel view) {
        if (buttons.containsKey(screen)) {
            throw new IllegalArgumentException("Screen already registered: " + screen);
        }
        JToggleButton button = new JToggleButton(screen.title);
        button.setUI(new BasicToggleButtonUI());
        button.setFont(Theme.ACTION);
        button.setMnemonic(KeyEvent.VK_1 + screen.ordinal());
        button.setToolTipText(screen.title + " (Alt+" + (screen.ordinal() + 1) + ")");
        button.setContentAreaFilled(false);
        button.setOpaque(true);
        button.addItemListener(event -> styleTab(button));
        button.addFocusListener(new FocusAdapter() {
            @Override
            public void focusGained(FocusEvent event) {
                styleTab(button);
            }

            @Override
            public void focusLost(FocusEvent event) {
                styleTab(button);
            }
        });
        styleTab(button);
        button.addActionListener(event -> model.navigateTo(screen));
        buttons.put(screen, button);
        group.add(button);
        navigation.add(button);
        cards.add(view, screen.name());
        if (screen == model.getActive()) {
            showActive();
        }
    }

    private static void styleTab(JToggleButton tab) {
        boolean active = tab.isSelected();
        tab.setBackground(active ? Theme.TINT : Theme.PAPER);
        tab.setForeground(active ? Theme.BLUE : Theme.MUTED);
        tab.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 3, 0, active ? Theme.BLUE : Theme.PAPER),
                BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(
                        tab.hasFocus() ? Theme.BLUE : tab.getBackground()),
                        BorderFactory.createEmptyBorder(Theme.SM - 1, Theme.LG - 1, Theme.SM - 1, Theme.LG - 1))));
    }

    private void showActive() {
        Screen active = model.getActive();
        buttons.get(active).setSelected(true);
        layout.show(cards, active.name());
    }
}
