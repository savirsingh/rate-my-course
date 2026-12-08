package ratemycourse.app;

import java.awt.Rectangle;
import java.awt.Graphics2D;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import javax.imageio.ImageIO;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.MenuSelectionManager;
import ratemycourse.view.ReviewFormDriver;
import ratemycourse.view.ReviewInspector;
import ratemycourse.view.ViewManager;

import static org.junit.jupiter.api.Assertions.*;
import static ratemycourse.app.CourseFlowDriver.button;
import static ratemycourse.app.CourseFlowDriver.children;
import static ratemycourse.app.CourseFlowDriver.edt;
import static ratemycourse.app.CourseFlowDriver.field;
import static ratemycourse.app.CourseFlowDriver.label;
import static ratemycourse.app.CourseFlowDriver.review;

/** Optional desktop acceptance run on a disposable, full-size fixture. Restart mode is run in another JVM. */
public final class FinalUsabilityWalkthrough {
    private static final String COMMENT = "The weekly design critiques made my final project easier to explain.";
    private final JFrame frame;
    private final CourseFlowDriver ui;
    private final Path captures;

    private FinalUsabilityWalkthrough(Path captures, AppBuilder builder) {
        this.captures = captures;
        frame = new JFrame("Rate My Course — Synthetic demonstration reviews");
        ViewManager shell = builder.build();
        frame.setContentPane(shell);
        frame.setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
        frame.setSize(1200, 880);
        frame.setLocationRelativeTo(null);
        frame.setVisible(true);
        frame.toFront();
        ui = new CourseFlowDriver(shell, 160);
    }

    public static void main(String[] args) throws Exception {
        Path data = Path.of(args[1]).toAbsolutePath();
        if (!Files.isRegularFile(data.resolve("reviews.json")) || !Files.isRegularFile(data.resolve("report.json"))
                || !data.toRealPath().startsWith(Path.of("target").toRealPath())) {
            throw new IllegalArgumentException("Use a disposable generated review dataset under target.");
        }
        System.setProperty("reviews.path", data.resolve("reviews.json").toString());
        System.setProperty("savedcourses.path", data.resolve("saved.json").toString());
        System.setProperty("reviews.synthetic", "true");
        System.setProperty("profile.id", "demo-profile");
        boolean restart = "restart".equals(args[0]);
        if (restart) {
            System.setProperty("catalogue.path", "scripts/fixtures/catalogue-2026-27.tsv");
        }
        Path captures = Path.of("docs/images/final-usability");
        Files.createDirectories(captures);
        AppBuilder builder = AppBuilder.configured();
        FinalUsabilityWalkthrough run = edt(() -> new FinalUsabilityWalkthrough(captures, builder));
        try {
            if (restart) {
                run.reopen();
            } else {
                run.walk();
            }
        } finally {
            edt(() -> {
                run.frame.dispose();
                return null;
            });
        }
    }

    private void walk() throws Exception {
        ui.find("CSC207", "");
        ui.select(ui.search, "CSC207H1");
        ui.await("ten original reviews", () -> label(ui.search, "10 reviews"));
        assertTrue(edt(() -> label(ui.search, "3.80") && label(ui.search, "4.50") && label(ui.search, "2.20")));
        Set<String> inspected = new HashSet<>();
        for (int page = 0; page < 10; page++) {
            String value = edt(() -> review(ui.search));
            assertTrue(value.contains("demo-reviewer-") && value.contains("Enjoyment") && value.contains("Workload"));
            inspected.add(value);
            if (page < 9) {
                ui.click(ui.search, "Older");
            }
        }
        assertEquals(10, inspected.size());
        revealReviews(ui.search);
        capture("review-inspector");
        ui.startCompare(ui.search);
        ui.await("second field focus", () -> field(ui.compare, 1).hasFocus());
        edt(() -> {
            field(ui.compare, 1).setText("psy100");
            return null;
        });
        ui.await("psychology suggestion", () -> MenuSelectionManager.defaultManager().getSelectedPath().length > 0
                && children(frame.getLayeredPane(), JList.class).stream().anyMatch(list ->
                "Course suggestions".equals(list.getAccessibleContext().getAccessibleName()) && list.isShowing()
                        && list.getModel().getSize() > 0));
        capture("course-autocomplete");
        ui.click(ui.compare, "Compare");
        ui.await("abbreviated comparison", () -> label(ui.compare, "Reviews: 10") && label(ui.compare, "4.70"));
        ui.click(ui.shell, "Find courses");
        ui.click(ui.search, "Write review");
        edt(() -> {
            assertEquals("CSC207H1", field(ui.submit, 0).getText());
            assertTrue(label(ui.submit, "Reviewer: demo-profile"));
            ReviewFormDriver.fill(ui.submit, "5", "2", "1");
            children(ui.submit, JTextArea.class).get(0).setText(COMMENT);
            return null;
        });
        ui.click(ui.submit, "Submit review");
        ui.await("confirmation", () -> label(ui.submit, "Review submitted for CSC207H1."));
        ui.click(ui.submit, "View course reviews");
        ui.await("new comment and averages", () -> updatedInspector(ui.search));
        capture("submitted-review");
        ui.click(ui.shell, "Compare courses");
        ui.await("updated comparison averages", () -> updatedComparison());
        capture("updated-comparison");
        ui.click(ui.shell, "Submit review");
        edt(() -> {
            field(ui.submit, 0).setText(" cSc207 ");
            return null;
        });
        ui.click(ui.submit, "Submit review");
        ui.await("duplicate rejection", () -> label(ui.submit, "You have already reviewed CSC207H1 for this term."));
        ui.click(ui.shell, "Find courses");
        assertTrue(edt(() -> updatedInspector(ui.search)));
        ui.click(ui.search, "Save selected course");
        ui.select(ui.saved, "CSC207H1");
        ui.await("saved-course inspector", () -> updatedInspector(ui.saved));
        ui.startCompare(ui.saved);
        System.out.println("Passed original ten reviews, both shortcuts, submission, UC1/UC3 averages, duplicate and save.");
    }

    private void reopen() throws Exception {
        ui.click(ui.shell, "Saved courses");
        ui.select(ui.saved, "CSC207H1");
        ui.await("reopened comment and summary", () -> updatedInspector(ui.saved));
        edt(() -> {
            frame.setSize(1024, 768);
            frame.validate();
            assertTrue(button(ui.saved, "Compare course").isShowing());
            return null;
        });
        revealReviews(ui.saved);
        capture("saved-offline-laptop");
        ui.startCompare(ui.saved);
        edt(() -> {
            field(ui.compare, 1).setText("psy100");
            return null;
        });
        ui.click(ui.compare, "Compare");
        ui.await("reopened comparison", this::updatedComparison);
        System.out.println("Passed offline restart, persisted save and comment, 11 reviews, and averages 3.91 / 4.27 / 2.09.");
    }

    private boolean updatedComparison() {
        return label(ui.compare, "Reviews: 11") && label(ui.compare, "3.91") && label(ui.compare, "4.27") && label(ui.compare, "2.09")
                && label(ui.compare, "Reviews: 10");
    }

    private static boolean updatedInspector(JPanel panel) {
        return label(panel, "11 reviews") && label(panel, "3.91") && label(panel, "4.27") && label(panel, "2.09")
                && review(panel).contains(COMMENT);
    }

    private void revealReviews(JPanel screen) throws Exception {
        edt(() -> {
            JComponent reviews = children(screen, ReviewInspector.class).get(0);
            reviews.scrollRectToVisible(new Rectangle(0, 0, reviews.getWidth(), reviews.getHeight()));
            return null;
        });
    }

    private void capture(String name) throws Exception {
        BufferedImage image = edt(() -> {
            frame.validate();
            JComponent content = frame.getRootPane();
            AffineTransform dpi = frame.getGraphicsConfiguration().getDefaultTransform();
            BufferedImage pixels = new BufferedImage((int) Math.ceil(content.getWidth() * dpi.getScaleX()),
                    (int) Math.ceil(content.getHeight() * dpi.getScaleY()), BufferedImage.TYPE_INT_RGB);
            Graphics2D graphics = pixels.createGraphics();
            try {
                graphics.transform(dpi);
                content.printAll(graphics);
            } finally {
                graphics.dispose();
            }
            return pixels;
        });
        ImageIO.write(image, "png", captures.resolve(name + ".png").toFile());
        System.out.println("Captured " + name);
    }
}
