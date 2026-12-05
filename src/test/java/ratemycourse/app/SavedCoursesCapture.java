package ratemycourse.app;

import java.awt.Component;
import java.awt.Container;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import javax.imageio.ImageIO;
import javax.swing.AbstractButton;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import ratemycourse.dataaccess.InMemoryReviewRepository;
import ratemycourse.dataaccess.JsonSavedCourseRepository;
import ratemycourse.dataaccess.TsvCourseCatalogue;
import ratemycourse.usecase.gateway.DataAccessException;
import ratemycourse.view.CourseBrowser;
import ratemycourse.view.SavedCoursesView;
import ratemycourse.view.ViewManager;

/** Optional evidence tool: paints actual assembled Swing cards, without desktop interaction or native chrome. */
public final class SavedCoursesCapture {
    private SavedCoursesCapture() {
    }

    public static void main(String[] args) throws Exception {
        System.setProperty("java.awt.headless", "true");
        Path output = Path.of("target", "uc4-captures");
        Files.createDirectories(output);
        Path runtime = Files.createTempDirectory(output, "runtime-");
        JsonSavedCourseRepository saved = new JsonSavedCourseRepository(runtime.resolve("saved.json"));
        TsvCourseCatalogue catalog = TsvCourseCatalogue.bundledDemo();
        InMemoryReviewRepository reviews = new InMemoryReviewRepository();
        ViewManager shell = open(new AppBuilder(catalog, catalog, "Offline demo catalog", reviews,
                "Local reviews", reviews, saved, "demo-profile"));
        try {
            CourseBrowser search = children(shell, CourseBrowser.class).get(0);
            await(() -> button(search, "Search").isEnabled() && list(search).getModel().getSize() == 8);
            edt(() -> {
                list(search).setSelectedIndex(2);
                return null;
            });
            capture(shell, output.resolve("uc4-search-save.png"));
            edt(() -> {
                button(search, "Save selected course").doClick(0);
                return null;
            });
            SavedCoursesView view = children(shell, SavedCoursesView.class).get(0);
            await(() -> button(view, "Refresh").isEnabled() && list(view).getModel().getSize() == 1);
            edt(() -> {
                list(view).setSelectedIndex(0);
                return null;
            });
            capture(shell, output.resolve("uc4-saved-courses.png"));
        } finally {
            close(shell);
        }
        ViewManager unavailable = open(new AppBuilder(catalog, code -> {
            throw new DataAccessException("Offline for capture");
        }, "Offline demo catalog", reviews, "Local reviews", reviews,
                new JsonSavedCourseRepository(runtime.resolve("saved.json")), "demo-profile"));
        try {
            edt(() -> {
                button(unavailable, "Saved courses").doClick(0);
                return null;
            });
            SavedCoursesView view = children(unavailable, SavedCoursesView.class).get(0);
            await(() -> button(view, "Refresh").isEnabled() && list(view).getModel().getSize() == 1);
            edt(() -> {
                list(view).setSelectedIndex(0);
                return null;
            });
            capture(unavailable, output.resolve("uc4-metadata-unavailable.png"));
        } finally {
            close(unavailable);
        }
        System.out.println("Wrote three automated Swing captures to " + output.toAbsolutePath());
    }

    private static ViewManager open(AppBuilder builder) throws Exception {
        return edt(() -> {
            ViewManager shell = builder.build();
            JPanel host = new JPanel();
            host.setVisible(false);
            host.add(shell);
            host.addNotify();
            shell.setSize(1100, 560);
            layout(shell);
            return shell;
        });
    }

    private static void close(ViewManager shell) throws Exception {
        edt(() -> {
            shell.getParent().removeNotify();
            return null;
        });
    }

    private static void capture(ViewManager shell, Path path) throws Exception {
        BufferedImage snapshot = edt(() -> {
            layout(shell);
            BufferedImage image = new BufferedImage(shell.getWidth(), shell.getHeight(), BufferedImage.TYPE_INT_RGB);
            Graphics2D graphics = image.createGraphics();
            try {
                shell.printAll(graphics);
            } finally {
                graphics.dispose();
            }
            return image;
        });
        ImageIO.write(snapshot, "png", path.toFile());
    }

    private static void layout(Container parent) {
        parent.doLayout();
        for (Component component : parent.getComponents()) {
            if (component instanceof Container) {
                layout((Container) component);
            }
        }
    }

    private static JList<?> list(Container parent) {
        return children(parent, JList.class).get(0);
    }

    private static AbstractButton button(Container parent, String title) {
        return children(parent, AbstractButton.class).stream().filter(item -> title.equals(item.getText())).findFirst().orElseThrow();
    }

    private static <T extends Component> List<T> children(Container parent, Class<T> type) {
        List<T> matches = new ArrayList<>();
        for (Component component : parent.getComponents()) {
            if (type.isInstance(component)) {
                matches.add(type.cast(component));
            }
            if (component instanceof Container) {
                matches.addAll(children((Container) component, type));
            }
        }
        return matches;
    }

    private static void await(BooleanSupplier condition) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!edt(condition::getAsBoolean)) {
            if (System.nanoTime() > deadline) {
                throw new IllegalStateException("Swing capture timed out");
            }
            Thread.sleep(10);
        }
    }

    private static <T> T edt(Callable<T> action) throws Exception {
        FutureTask<T> task = new FutureTask<>(action);
        SwingUtilities.invokeAndWait(task);
        return task.get();
    }
}
