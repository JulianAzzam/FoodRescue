import com.foodrescue.client.FoodRescueClient;
import com.foodrescue.client.views.DonationViews;
import com.foodrescue.common.*;
import com.foodrescue.common.enums.AccountStatus;
import com.foodrescue.common.enums.StorageRequirement;
import com.foodrescue.server.persistence.DatabaseAdapter;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.Persistence;
import javafx.application.Platform;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.stage.Stage;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

/** Run this main in IntelliJ with the server test classpath. No MySQL setup or real accounts required. */
public final class DonationDemo {
    private static DatabaseAdapter isolatedDatabase() throws Exception {
        var constructor = DatabaseAdapter.class.getDeclaredConstructor(EntityManagerFactory.class);
        constructor.setAccessible(true);
        return constructor.newInstance(Persistence.createEntityManagerFactory("foodrescue", Map.of(
                "jakarta.persistence.jdbc.driver", "org.h2.Driver",
                "jakarta.persistence.jdbc.url", "jdbc:h2:mem:demo_" + UUID.randomUUID() + ";NON_KEYWORDS=VALUE",
                "jakarta.persistence.jdbc.user", "sa", "jakarta.persistence.jdbc.password", "",
                "hibernate.hbm2ddl.auto", "create-drop")));
    }

    public static void main(String[] args) throws Exception {
        try (var db = isolatedDatabase()) {
            var now = LocalDateTime.now().withNano(0);
            var menu = new Menu(List.of(
                    new MenuItem(null, "Lentil soup", true, true, List.of(), List.of("Lentils", "Onions"), "Soup"),
                    new MenuItem(null, "Wholegrain rolls", true, true, List.of("Wheat"), List.of("Flour", "Yeast"), "Bakery"),
                    new MenuItem(null, "Apple tart", true, true, List.of("Nuts"), List.of("Apples", "Almonds"), "Dessert")
            ), true, true);
            var restaurant = db.create(new Restaurant(null, "cafe@example.org", DonationTestSession.HASH, "Carmel Cafe", now, now,
                    null, null, AccountStatus.ACCEPTED, new Location(32.8, 34.99, null, "Carmel Cafe"), menu));
            var org = db.create(new Organization(null, "org@example.org", DonationTestSession.HASH, "Haifa Pantry", now, now,
                    null, null, AccountStatus.ACCEPTED, new Location(32.81, 34.99, null, "Haifa Pantry"),
                    new Storage(null, 80, 5, true, false, 4),
                    new OrganizationPreferences(List.of("Soup", "Bakery"), List.of("Nuts"), false, false, 10, null),
                    null, new ArrayList<>()));
            db.create(new Volunteer(null, "driver@example.org", DonationTestSession.HASH, "Sam",
                    now, now, null, null, AccountStatus.ACCEPTED, null, null));
            var controller = new DonationController(() -> db);
            for (int i = 0; i < menu.getItems().size(); i++) {
                var draft = Donation.draft(restaurant.getId());
                draft.addItem(DonationItem.selection(menu.getItems().get(i).getId(), 6 + i * 2, 0.25));
                draft.setLatestPickupAt(now.plusHours(i + 2));
                draft.setExpiresAt(now.plusHours(i + 5));
                draft.setStorageRequirement(i == 0 ? StorageRequirement.REFRIGERATED : StorageRequirement.AMBIENT);
                draft.setMaxDeliveryDuration(Duration.ofMinutes(30));
                draft.setFreshness("Prepared today");
                draft.setFoodCondition("Sealed portions");
                draft.setPackaging("Individual containers");
                draft.setHandlingDeclaration("Kept sealed after preparation");
                controller.createDonation(draft);
            }
            var dispatcher = new RequestDispatcher(new MenuController(db), controller, new IncidentController(),
                    new SettingsController(), new AdminController(), new AuthenticationController(db));
            try (var server = new FoodRescueServer("127.0.0.1", 0, dispatcher)) {
                server.listen();
                try (var connection = new FoodRescueClient("127.0.0.1", server.getPort())) {
                    connection.connect();
                    var publisherApi = DonationTestSession.client(connection, restaurant.getEmail());
                    var readerApi = DonationTestSession.client(connection, org.getEmail());
                    Platform.startup(() -> Platform.setImplicitExit(false));
                    try {
                        var closed = new CountDownLatch(1);
                        var task = new FutureTask<>(() -> {
                            Parent publisher = DonationViews.restaurant(publisherApi, restaurant.getId());
                            Parent reader = DonationViews.organization(readerApi, org.getId());
                            var tabs = new TabPane(new Tab("Restaurant", publisher), new Tab("Organization", reader));
                            tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
                            tabs.getSelectionModel().selectedIndexProperty().addListener((obs, before, after) -> {
                                if (after.intValue() == 1) ((javafx.scene.control.Button) reader.lookup("#search")).fire();
                            });
                            var scene = new Scene(tabs, 1050, 720);
                            if (!List.of(args).contains("--check")) {
                                Stage window = new Stage();
                                window.setTitle("FoodRescue • Sample accounts • Temporary data");
                                window.setScene(scene);
                                window.setMinWidth(900);
                                window.setMinHeight(560);
                                window.setOnHidden(e -> closed.countDown());
                                window.show();
                            }
                            return tabs;
                        });
                        Platform.runLater(task);
                        TabPane tabs = task.get(20, TimeUnit.SECONDS);
                        if (List.of(args).contains("--check")) DonationUiCheck.run(tabs, server.getPort());
                        else closed.await();
                    } finally {
                        Platform.exit();
                    }
                }
            }
        }
    }
}
