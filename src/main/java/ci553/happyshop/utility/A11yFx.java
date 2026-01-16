package ci553.happyshop.utility;

import javafx.animation.FadeTransition;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Control;
import javafx.scene.control.Tooltip;
import javafx.scene.effect.DropShadow;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.util.Duration;

import java.awt.Toolkit;

public final class A11yFx {

    private static double uiScale = 1.0; // tracks current scale for zoom in/out across the window

    private A11yFx() { } // prevents accidental instantiation (utility class)

    public static void applyReadableBaseStyle(Parent root) {
        root.setStyle(
                "-fx-background-color: #F6F6F6;" + // neutral light background (good contrast, not harsh white)
                        "-fx-font-family: Arial;" +        // simple readable font (dyslexia-friendlier than decorative fonts)
                        "-fx-font-size: 16px;" +           // larger default text for poor sight
                        "-fx-text-fill: #111111;"          // near-black text for strong contrast without glare
        );
    }

    public static void makeControlReadable(Control c) {
        c.setStyle(
                "-fx-font-family: Arial;" + // keeps input font consistent and readable
                        "-fx-font-size: 16px;"      // ensures text fields/areas are large enough
        );
    }

    public static void enableKeyboardZoom(Scene scene, Parent root) {

        scene.addEventFilter(KeyEvent.KEY_PRESSED, e -> { // listens for key presses anywhere in the scene

            if (!e.isControlDown()) { // only applies zoom when Ctrl is held (so normal typing is unaffected)
                return;
            }

            if (e.getCode() == KeyCode.EQUALS || e.getCode() == KeyCode.PLUS) { // Ctrl + or Ctrl =
                uiScale = Math.min(1.6, uiScale + 0.1); // caps zoom so layout doesn’t break
                applyScale(root); // applies zoom to the whole UI
                e.consume(); // prevents other handlers from also processing this key
            }

            if (e.getCode() == KeyCode.MINUS) { // Ctrl -
                uiScale = Math.max(0.8, uiScale - 0.1); // prevents zooming too small
                applyScale(root); // applies zoom to the whole UI
                e.consume(); // stops default minus behaviour
            }

            if (e.getCode() == KeyCode.DIGIT0) { // Ctrl 0 resets
                uiScale = 1.0; // resets zoom back to normal
                applyScale(root); // applies reset scaling
                e.consume(); // stops other handlers
            }
        });
    }

    private static void applyScale(Parent root) {
        root.setScaleX(uiScale); // scales horizontally
        root.setScaleY(uiScale); // scales vertically
    }

    public static void enhanceButton(Button b, String tooltipText) {

        b.setFocusTraversable(true); // allows keyboard users to tab to the button
        b.setPadding(new Insets(10, 14, 10, 14)); // increases click target size for motor accessibility

        if (tooltipText != null && !tooltipText.isBlank()) {
            b.setTooltip(new Tooltip(tooltipText)); // shows simple help text (good for learning disabilities)
        }

        DropShadow hoverShadow = new DropShadow(); // creates a non-colour-only hover cue (better for colourblindness)

        b.setOnMouseEntered(e -> {
            b.setEffect(hoverShadow); // adds shadow on hover (clear feedback)
            b.setScaleX(1.02);        // slightly grows button (visible but subtle)
            b.setScaleY(1.02);        // keeps proportions
        });

        b.setOnMouseExited(e -> {
            b.setEffect(null); // removes shadow when not hovering
            b.setScaleX(1.0);  // returns to normal size
            b.setScaleY(1.0);  // returns to normal size
        });

        b.addEventFilter(javafx.event.ActionEvent.ACTION, e -> {
            Toolkit.getDefaultToolkit().beep(); // simple click sound (works without shipping audio files)
        });
    }

    public static void fadeIn(Node node) {
        FadeTransition ft = new FadeTransition(Duration.millis(220), node); // short fade that doesn’t slow the user down
        ft.setFromValue(0.0); // starts invisible
        ft.setToValue(1.0);   // ends fully visible
        ft.play();            // runs transition
    }

    public static void fadeSwap(Parent container, Node newNode) {

        FadeTransition out = new FadeTransition(Duration.millis(160), container); // fades container slightly out
        out.setFromValue(1.0); // starts visible
        out.setToValue(0.0);   // fades down
        out.setOnFinished(e -> {
            // this method is designed for simple “swap last child” containers like your hbRoot
            A11yFx.fadeIn(newNode); // fades in the new page so the change feels smooth
            FadeTransition in = new FadeTransition(Duration.millis(160), container); // fades container back in
            in.setFromValue(0.0); // starts faded out
            in.setToValue(1.0);   // returns visible
            in.play();            // runs fade in
        });
        out.play(); // runs fade out
    }
}
