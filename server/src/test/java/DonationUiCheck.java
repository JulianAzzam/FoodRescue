import com.foodrescue.client.ClientApp;
import javafx.application.Platform;
import javafx.stage.Stage;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/** Optional graphical integration check. Run DonationDemo with --check on a desktop. */
final class DonationUiCheck {
    private static <T> T fx(Callable<T> operation) throws Exception {
        var task = new FutureTask<>(operation);
        Platform.runLater(task);
        return task.get(10, TimeUnit.SECONDS);
    }

    private static void await(String description, Callable<Boolean> ready) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (System.nanoTime() < deadline) {
            if (fx(ready)) return;
            Thread.sleep(40);
        }
        fail("Timed out waiting for " + description);
    }

    private static void fill(Node view, String name, String value) {
        ((TextField) view.lookup("#" + name)).setText(value);
    }

    static void run(TabPane tabs, int port) throws Exception {
        Node form = fx(() -> {
            tabs.applyCss();
            tabs.layout();
            return tabs.getTabs().getFirst().getContent();
        });
        Node org = fx(() -> tabs.getTabs().getLast().getContent());
        await("restaurant menu", () -> !form.lookup("#publish").isDisabled());
        await("initial results", () -> !org.lookup("#filters").isDisabled());
        fx(() -> {
            var button = (Button) form.lookup("#publish");
            button.fire();
            assertTrue(((Label) form.lookup("#status")).getText().contains("Select at least"));
            var menu = (VBox) form.lookup("#menuRows");
            assertEquals(3, menu.getChildren().size());
            for (Node node : menu.getChildren()) {
                var row = (HBox) node;
                var check = (CheckBox) row.lookup(".check-box");
                if (check.getText().equals("Apple tart")) continue;
                check.fire();
                ((TextField) row.getChildren().get(1)).setText("2");
                ((TextField) row.getChildren().get(2)).setText("0.5");
            }
            assertTrue(((Label) form.lookup("#total")).getText().contains("2.00 kg"));
            var now = LocalDateTime.now();
            var format = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm");
            fill(form, "latest", format.format(now.plusHours(1)));
            fill(form, "expiry", format.format(now.plusHours(4)));
            fill(form, "minutes", "45");
            fill(form, "condition", "Sealed");
            fill(form, "freshness", "Fresh");
            fill(form, "packaging", "Box");
            fill(form, "handling", "Kept refrigerated");
            ((ComboBox<?>) form.lookup("#storage")).getSelectionModel().select(1);
            button.fire();
            assertTrue(button.isDisabled());
            return null;
        });
        await("publication", () -> ((Label) form.lookup("#status")).getText().startsWith("Published"));
        var results = fx(() -> {
            tabs.getSelectionModel().selectLast();
            tabs.applyCss();
            tabs.layout();
            return (TableView<?>) org.lookup("#results");
        });
        await("three matching donations", () -> results.getItems().size() == 3);
        await("published details", () -> org.lookup("#details").lookupAll(".label").stream()
                .anyMatch(node -> ((Label) node).getText().equals("Kept refrigerated")));
        fx(() -> {
            ((ComboBox<?>) org.lookup("#mode")).getSelectionModel().selectLast();
            ((Button) org.lookup("#search")).fire();
            return null;
        });
        await("four available donations", () -> results.getItems().size() == 4);
        fx(() -> {
            fill(org, "category", "Dessert");
            ((Button) org.lookup("#search")).fire();
            return null;
        });
        await("allergen warning", () -> results.getItems().size() == 1 && org.lookup("#details")
                .lookupAll(".label").stream().anyMatch(node -> ((Label) node).getText().contains("Excluded allergen: Nuts")));
        assertTrue(fx(() -> button(org, "Request an open volunteer") == null));
        checkNavigation(port);
        System.out.println("Donation UI check passed");
    }

    private static Button button(Node root, String label) {
        return root.lookupAll(".button").stream().filter(Button.class::isInstance)
                .map(Button.class::cast).filter(b -> label.equals(b.getText())).findFirst().orElse(null);
    }

    private static void click(Stage stage, String label) throws Exception {
        await(label, () -> {
            var control = button(stage.getScene().getRoot(), label);
            if (control == null || control.isDisabled()) return false;
            control.fire();
            return true;
        });
    }

    private static void login(Stage stage, String email) throws Exception {
        await("login screen", () -> stage.getScene().lookup("#emailField") != null);
        fx(() -> {
            fill(stage.getScene().getRoot(), "emailField", email);
            fill(stage.getScene().getRoot(), "passwordField", DonationTestSession.PASSWORD);
            return null;
        });
        click(stage, "Login");
    }

    private static void checkNavigation(int port) throws Exception {
        var app = fx(ClientApp::new);
        var stage = fx(() -> {
            var window = new Stage();
            app.start(window);
            for (Node node : window.getScene().getRoot().lookupAll(".text-field")) {
                TextField field = (TextField) node;
                field.setText(field.getPromptText().equals("Server port") ? Integer.toString(port) : "127.0.0.1");
            }
            return window;
        });
        try {
            click(stage, "Connect");
            click(stage, "Register");
            click(stage, "Back to Login");
            login(stage, "cafe@example.org");
            click(stage, "Manage my menu");
            click(stage, "Back to dashboard");
            click(stage, "Create donation");
            await("menu for donation", () -> !stage.getScene().lookup("#publish").isDisabled());
            click(stage, "Back to dashboard");
            click(stage, "Deliveries");
            click(stage, "Back to dashboard");
            click(stage, "Logout");

            login(stage, "org@example.org");
            click(stage, "Find donations");
            click(stage, "Request an open volunteer");
            await("reservation", () -> ((Label) stage.getScene().lookup("#status"))
                    .getText().startsWith("Reservation started"));
            click(stage, "Back to dashboard");
            click(stage, "Reservations and deliveries");
            await("cancel option", () -> button(stage.getScene().getRoot(), "Cancel reservation") != null);
            click(stage, "Back to dashboard");
            click(stage, "Logout");

            login(stage, "driver@example.org");
            click(stage, "Deliveries");
            click(stage, "Accept open assignment");
            click(stage, "Confirm pickup");
            click(stage, "Confirm arrival");
            awaitStatus(stage, "AWAITING_CONFIRMATION");
            click(stage, "Back to dashboard");
            click(stage, "Logout");

            login(stage, "org@example.org");
            click(stage, "Reservations and deliveries");
            click(stage, "Confirm receipt");
            awaitStatus(stage, "DELIVERED");
        } finally {
            fx(() -> {
                app.stop();
                stage.close();
                return null;
            });
        }
    }

    private static void awaitStatus(Stage stage, String status) throws Exception {
        await(status, () -> stage.getScene().getRoot().lookupAll(".label").stream()
                .anyMatch(node -> node instanceof Label label && label.getText() != null && label.getText().endsWith(status)));
    }
}
