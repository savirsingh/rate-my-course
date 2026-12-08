package ratemycourse.app;

import javax.swing.JFrame;
import javax.swing.SwingUtilities;

/** Entry point for the shared Swing application. */
public final class Main {
    private Main() {
    }

    public static void main(String[] args) {
        AppBuilder builder = AppBuilder.configured();
        SwingUtilities.invokeLater(() -> {
            JFrame window = new JFrame(Boolean.getBoolean("reviews.synthetic")
                    ? "Rate My Course - " + AppBuilder.SYNTHETIC_REVIEWS : "Rate My Course");
            window.setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
            window.setContentPane(builder.build());
            window.setSize(1100, 740);
            window.setLocationRelativeTo(null);
            window.setVisible(true);
        });
    }
}
