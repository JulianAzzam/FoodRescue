import com.foodrescue.client.FoodRescueClient;
import com.foodrescue.client.views.IncidentView;
import com.foodrescue.common.*;
import com.foodrescue.common.communication.Request;
import com.foodrescue.common.communication.Response;
import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.Node;
import javafx.scene.Scene;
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
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/** Optional desktop smoke test, run with -Dincident.ui=true using the existing H2 fixture. */
public final class IncidentUiScenario {
    private static Stage window;

    public static void run(UUID donation, Volunteer driver, Organization owner, Volunteer next, Admin admin)
            throws Exception {
        var session = new AtomicReference<User>();
        RequestDispatcher dispatcher = new RequestDispatcher() {
            @Override public Response dispatch(Request request) {
                return dispatch(request, session.get());
            }
        };
        Platform.startup(() -> Platform.setImplicitExit(false));
        try (var server = new FoodRescueServer("127.0.0.1", 0, dispatcher)) {
            server.listen();
            exerciseWorkspace(server.getPort(), session, donation, driver, owner, next, admin);
        } finally {
            fx(() -> {
                for (Window w : java.util.List.copyOf(Window.getWindows())) w.hide();
                return null;
            });
            Platform.exit();
        }
    }

    private static void exerciseWorkspace(int port, AtomicReference<User> session, UUID donation,
                                          Volunteer driver, Organization owner, Volunteer next, Admin admin)
            throws Exception {
        try (var client = new FoodRescueClient("127.0.0.1", port)) {
            client.connect();
            window = fx(() -> {
                var loader = new FXMLLoader(IncidentView.class.getResource("/incident-view.fxml"));
                var stage = new Stage();
                double height = Math.min(780, javafx.stage.Screen.getPrimary().getVisualBounds().getHeight() - 55);
                stage.setScene(new Scene(loader.load(), 1040, height));
                IncidentView view = loader.getController();
                view.setClient(client);
                stage.setOnHidden(event -> view.dispose());
                stage.show();
                return stage;
            });
            click("loadDonations");
            status("Authentication required");
            session.set(driver);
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

            session.set(owner);
            tab(2);
            click("loadDonations");
            select("donation");
            click("loadOrganization");
            select("equipment");
            click("findCandidates");
            select("candidates");
            capture("organization");
            click("publish");
            status("Offer opened");
            session.set(next);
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
            session.set(driver);
            tab(0);
            click("loadOutgoing");
            click("confirmOutgoing");
            status("Both confirmed");

            session.set(next);
            click("loadDonations");
            select("donation");
            input("breakdown", "Vehicle needs assistance.");
            input("latitude", "32.09");
            input("longitude", "34.80");
            click("reportTransport");
            tab(3);
            input("problem", "Broken seal");
            input("description", "Package seal came loose at the second stop.");
            click("submitSafety");
            status("Safety report submitted");
            session.set(owner);
            tab(2);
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
            session.set(driver);
            tab(1);
            click("myPickups");
            select("pickups");
            click("loadPickup");
            click("confirmIncoming");
            session.set(next);
            tab(0);
            click("loadOutgoing");
            click("confirmOutgoing");
            status("Both confirmed");
            session.set(owner);
            tab(3);
            input("problem", "Damaged packaging");
            input("description", "The outer seal was broken during transport.");
            capture("food-safety");
            click("submitSafety");
            status("Safety report submitted");

            session.set(admin);
            tab(4);
            click("activeCases");
            select("cases");
            click("inspect");
            status("Donation loaded");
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
        }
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
        await(() -> !node("workspace").isDisabled());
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
