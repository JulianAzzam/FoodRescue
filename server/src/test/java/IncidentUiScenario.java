import com.foodrescue.client.ClientApp;
import com.foodrescue.common.*;
import com.foodrescue.server.persistence.DatabaseAdapter;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.stage.Stage;
import javafx.stage.Window;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/** Optional desktop smoke test, run with -Dincident.ui=true using the existing H2 fixture. */
public final class IncidentUiScenario {
    private static Stage mainWindow;
    private static Stage window;

    public static void run(UUID donation, Volunteer driver, Organization owner, Volunteer next, Admin admin)
            throws Exception {
        String hash = PasswordHasher.hashPassword("Rescue123");
        DatabaseAdapter.getInstance().execute(em -> {
            // A legacy donation can have a partial set of restaurant declarations.
            em.find(Donation.class, donation).setPackaging("Sealed containers");
            for (User actor : java.util.List.of(driver, owner, next, admin)) {
                em.find(User.class, actor.getId()).setPasswordHash(hash);
            }
            return null;
        });
        RequestDispatcher dispatcher = new RequestDispatcher();
        Platform.startup(() -> Platform.setImplicitExit(false));
        ClientApp app = fx(ClientApp::new);
        try (var server = new FoodRescueServer("127.0.0.1", 0, dispatcher)) {
            server.listen();
            window = fx(() -> {
                Stage main = new Stage();
                app.start(main);
                return main;
            });
            mainWindow = window;
            input("serverHost", "127.0.0.1");
            input("serverPort", Integer.toString(server.getPort()));
            click("connect");
            await(() -> app.getClient() != null && app.getClient().isConnected()
                    && window.getScene().lookup("#connect") == null);
            fx(() -> {
                app.openIncidents();
                assertTrue(Window.getWindows().stream().noneMatch(w -> w.getScene().lookup("#workspace") != null));
                return null;
            });
            open(app, driver);
            click("loadDonations");
            select("donation");
            click("reportTransport");
            status("Describe");
            input("breakdown", "Heavy traffic");
            click("delay");
            status("Delay recorded");
            input("breakdown", "The van broke down outside the station.");
            input("landmark", "North entrance, station forecourt");
            input("latitude", "100");
            input("longitude", "34.78");
            click("reportTransport");
            status("Enter latitude");
            input("latitude", "32.08");
            click("reportTransport");
            status("Pickup point saved");
            assertTrue(fx(() -> node("reportTransport").isDisabled()));
            capture("volunteer");

            open(app, owner);
            click("loadDonations");
            select("donation");
            click("loadOrganization");
            select("equipment");
            click("findCandidates");
            select("candidates");
            capture("organization");
            click("publish");
            status("Offer opened");
            open(app, next);
            tab(1);
            click("loadOffers");
            fx(() -> {
                ((ListView<?>) node("offers")).getSelectionModel().selectFirst();
                return null;
            });
            click("accept");
            status("Offer accepted");
            capture("replacement");
            click("confirmIncoming");
            status("Confirmation saved");
            click("loadPickup");
            assertTrue(fx(() -> node("confirmIncoming").isDisabled()));
            open(app, driver);
            click("loadDonations");
            select("donation");
            click("loadOutgoing");
            click("confirmOutgoing");
            status("Both confirmed");

            open(app, next);
            click("loadDonations");
            select("donation");
            input("breakdown", "Vehicle needs assistance.");
            input("latitude", "32.09");
            input("longitude", "34.80");
            click("reportTransport");
            tab(2);
            input("problem", "Broken seal");
            input("description", "Package seal came loose at the second stop.");
            click("submitSafety");
            status("Safety report submitted");
            open(app, owner);
            click("loadDonations");
            select("donation");
            click("loadOrganization");
            select("equipment");
            click("findCandidates");
            select("candidates");
            click("publish");
            status("Offer opened");
            click("findCandidates");
            select("candidates");
            click("assign");
            status("Replacement assigned");
            click("withdraw");
            status("Assignment withdrawn");
            click("findCandidates");
            select("candidates");
            click("assign");
            status("Replacement assigned");
            open(app, driver);
            tab(1);
            click("myPickups");
            select("pickups");
            click("loadPickup");
            click("confirmIncoming");
            open(app, next);
            click("loadDonations");
            select("donation");
            click("loadOutgoing");
            click("confirmOutgoing");
            status("Both confirmed");
            open(app, owner);
            tab(1);
            click("loadDonations");
            select("donation");
            input("problem", "Damaged packaging");
            input("description", "The outer seal was broken during transport.");
            capture("food-safety");
            click("submitSafety");
            status("Safety report submitted");

            open(app, admin);
            click("activeCases");
            select("cases");
            click("inspect");
            status("Donation loaded");
            String inspection = fx(() -> ((TextArea) node("inspection")).getText());
            assertTrue(inspection.contains("Packaging: Sealed containers"));
            assertTrue(inspection.contains("Handling: Not provided"));
            assertFalse(inspection.contains("Restaurant declarations unavailable"));
            assertFalse(inspection.contains(": null"));
            input("lookupId", donation.toString());
            click("lookup");
            status("Donation loaded");
            click("loadReports");
            assertEquals(2, fx(() -> ((ComboBox<?>) node("reports")).getItems().size()));
            select("reports");
            click("inspect");
            status("Report loaded");
            input("notes", "Contacted the receiving organization.");
            click("review");
            input("notes", "Isolate the package for inspection.");
            click("block");
            status("BLOCKED");
            click("blockedCases");
            select("cases");
            click("inspect");
            assertTrue(fx(() -> ((TextArea) node("inspection")).getText().contains("Isolate the package")));
            input("notes", "Cleared for delivery.");
            click("unblock");
            status("IN_TRANSIT");
            input("notes", "New evidence of contamination.");
            click("block");
            input("notes", "Confirmed unsafe for distribution.");
            capture("administration");
            closure(false);
            assertFalse(fx(() -> node("closePermanently").isDisabled()));
            closure(true);
            status("PERMANENTLY_CLOSED");
            click("loadReports");
            select("reports");
            click("inspect");
            input("notes", "Organization informed.");
            click("resolve");
            status("Decision recorded");
        } finally {
            fx(() -> {
                app.stop();
                for (Window w : java.util.List.copyOf(Window.getWindows())) w.hide();
                return null;
            });
            Platform.exit();
        }
    }

    private static void open(ClientApp app, User actor) throws Exception {
        if (window != mainWindow) {
            fx(() -> { app.logout(); return null; });
            await(() -> app.getCurrentSession() == null && !window.isShowing());
            window = mainWindow;
        }
        input("emailField", actor.getEmail());
        input("passwordField", "Rescue123");
        click("loginButton");
        await(() -> app.getCurrentSession() != null);
        assertEquals(actor.getId(), fx(() -> app.getCurrentSession().getUserId()));
        window = fx(() -> {
            mainWindow.getScene().getRoot().lookupAll(".button").stream()
                    .filter(Button.class::isInstance).map(Button.class::cast)
                    .filter(b -> "Incident management".equals(b.getText())).findFirst().orElseThrow().fire();
            return Window.getWindows().stream().filter(Stage.class::isInstance).map(Stage.class::cast)
                    .filter(stage -> stage.getScene().lookup("#workspace") != null).findFirst().orElseThrow();
        });
        var expected = switch (Authorization.getUserRole(actor)) {
            case ADMIN -> java.util.List.of("Administration");
            case ORGANIZATION -> java.util.List.of("Organization", "Food safety");
            case VOLUNTEER -> java.util.List.of("Volunteer", "Replacement offers", "Food safety");
            default -> throw new AssertionError();
        };
        assertEquals(expected, fx(() -> ((TabPane) node("tabs")).getTabs().stream().map(Tab::getText).toList()));
    }

    private static void closure(boolean approve) throws Exception {
        Platform.runLater(() -> ((Button) node("closePermanently")).fire());
        await(() -> Window.getWindows().stream().anyMatch(w -> w.getScene().getRoot() instanceof DialogPane));
        fx(() -> {
            DialogPane dialog = Window.getWindows().stream().map(w -> w.getScene().getRoot())
                    .filter(DialogPane.class::isInstance).map(DialogPane.class::cast).findFirst().orElseThrow();
            ButtonType action = dialog.getButtonTypes().stream()
                    .filter(t -> (t == ButtonType.CANCEL) != approve).findFirst().orElseThrow();
            ((Button) dialog.lookupButton(action)).fire();
            return null;
        });
        await(() -> !node("workspace").isDisabled());
    }

    private static Node node(String id) {
        return java.util.Objects.requireNonNull(window.getScene().lookup("#" + id), id);
    }

    private static void click(String id) throws Exception {
        fx(() -> {
            Button b = (Button) node(id);
            assertFalse(b.isDisabled(), id);
            b.fire();
            return null;
        });
        await(() -> window.getScene().lookup("#workspace") == null || !node("workspace").isDisabled());
    }

    private static void status(String expected) throws Exception {
        String message = fx(() -> ((Label) node("status")).getText());
        assertTrue(message.contains(expected), expected + " / " + message);
    }

    private static void input(String id, String value) throws Exception {
        fx(() -> { ((TextInputControl) node(id)).setText(value); return null; });
    }

    private static void tab(int index) throws Exception {
        fx(() -> {
            ((TabPane) node("tabs")).getSelectionModel().select(index);
            window.getScene().getRoot().applyCss();
            window.getScene().getRoot().layout();
            return null;
        });
    }

    private static void select(String id) throws Exception {
        fx(() -> {
            var box = (ComboBox<?>) node(id);
            assertFalse(box.getItems().isEmpty(), id);
            box.getSelectionModel().selectFirst();
            return null;
        });
    }

    private static void capture(String name) throws Exception {
        var image = fx(() -> window.getScene().snapshot(null));
        int w = (int) image.getWidth(), h = (int) image.getHeight();
        BufferedImage output = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        int[] pixels = new int[w * h];
        image.getPixelReader().getPixels(0, 0, w, h, javafx.scene.image.PixelFormat.getIntArgbInstance(),
                pixels, 0, w);
        output.setRGB(0, 0, w, h, pixels, 0, w);
        Path folder = Files.createDirectories(Path.of("target", "incident-ui"));
        ImageIO.write(output, "png", folder.resolve(name + ".png").toFile());
    }

    private static void await(Callable<Boolean> ready) throws Exception {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
        while (!fx(ready)) {
            if (System.nanoTime() > end) fail("Timed out waiting for JavaFX");
            Thread.sleep(25);
        }
    }

    private static <T> T fx(Callable<T> action) throws Exception {
        FutureTask<T> task = new FutureTask<>(action);
        Platform.runLater(task);
        return task.get(8, TimeUnit.SECONDS);
    }
}
