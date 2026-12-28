import com.foodrescue.client.DonationClient;
import com.foodrescue.client.FoodRescueClient;
import com.foodrescue.common.*;
import com.foodrescue.common.communication.*;
import com.foodrescue.common.enums.AccountStatus;
import com.foodrescue.common.enums.AssignmentMode;
import com.foodrescue.common.enums.StorageRequirement;
import com.foodrescue.server.persistence.DatabaseAdapter;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.Persistence;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * POST-04 demo: the real FoodRescueServer on port 3000 with a temporary H2 database (no MySQL needed),
 * three sample restaurants at different points in Haifa and one donation from each.
 * Run this main, start ClientApp, log in as org1@demo.org and open "Donation map".
 */
public final class MapDemoServer {

    private static final int PORT = 3000;

    private record Sample(String email, String name, double lat, double lng, String food, String category) { }

    private static final List<Sample> RESTAURANTS = List.of(
            new Sample("restaurant1@demo.org", "Sample Restaurant 1", 32.8150, 34.9890, "Vegetable soup", "Soup"),
            new Sample("restaurant2@demo.org", "Sample Restaurant 2", 32.7940, 34.9896, "Wholegrain rolls", "Bakery"),
            new Sample("restaurant3@demo.org", "Sample Restaurant 3", 32.7760, 35.0230, "Rice and lentils", "Cooked meals"));

    public static void main(String[] args) throws Exception {
        try (DatabaseAdapter database = temporaryDatabase()) {
            LocalDateTime now = LocalDateTime.now().withNano(0);
            database.execute(em -> {
                em.persist(new Organization(UUID.randomUUID(), "org1@demo.org", DonationTestSession.HASH,
                        "Organization 1", now, now, null, null, AccountStatus.ACCEPTED,
                        new Location(32.8050, 35.0000, null, "Organization 1"), null, null, null, new ArrayList<>()));
                for (Sample sample : RESTAURANTS) {
                    em.persist(new Restaurant(UUID.randomUUID(), sample.email(), DonationTestSession.HASH,
                            sample.name(), now, now, null, null, AccountStatus.ACCEPTED,
                            new Location(sample.lat(), sample.lng(), null, sample.name()),
                            new Menu(List.of(new MenuItem(null, sample.food(), true, true, List.of(),
                                    List.of(sample.food()), sample.category())), true, true)));
                }
                return null;
            });

            RequestDispatcher dispatcher = new RequestDispatcher(new MenuController(database),
                    new DonationController(() -> database), new IncidentController(), new SettingsController(),
                    new AdminController(), new AuthenticationController(database));

            try (FoodRescueServer server = new FoodRescueServer("0.0.0.0", PORT, dispatcher)) {
                server.listen();
                publishOneDonationPerRestaurant(now);
                System.out.println();
                System.out.println("FoodRescue MAP DEMO server is running on port " + PORT + " (temporary data, no MySQL).");
                System.out.println("Start ClientApp, connect to localhost : " + PORT + ", log in as an organization and open \"Donation map\":");
                System.out.println();
                System.out.printf("   %-22s password: %s%n", "org1@demo.org", DonationTestSession.PASSWORD);
                for (Sample sample : RESTAURANTS) {
                    System.out.printf("   %-22s password: %s%n", sample.email(), DonationTestSession.PASSWORD);
                }
                System.out.println();
                System.out.println("Press the red Stop button in IntelliJ to stop the server.");
                Thread.currentThread().join();
            }
        }
    }

    /** Publishes through the normal client request, like a restaurant would; the pickup is the restaurant's saved point. */
    private static void publishOneDonationPerRestaurant(LocalDateTime now) throws Exception {
        for (Sample sample : RESTAURANTS) {
            try (var connection = new FoodRescueClient("127.0.0.1", PORT)) {
                connection.connect();
                var login = connection.send(new Request(RequestType.LOGIN,
                        new LoginRequest(sample.email(), DonationTestSession.PASSWORD))).get(5, TimeUnit.SECONDS);
                if (!login.isSuccess()) throw new IllegalStateException(login.getError());
                var session = (LoginResponse) login.getPayload();
                UUID restaurantId = session.getUserId();
                DonationClient restaurant = new DonationClient(connection, session.getSessionId());
                var item = restaurant.menu(restaurantId).get(5, TimeUnit.SECONDS).getFirst();
                restaurant.create(new CreateDonationRequest(restaurantId,
                        List.of(new CreateDonationRequest.Selection(item.menuItemId(), 10, 0.4)), null,
                        AssignmentMode.OPEN_VOLUNTEER, now.minusHours(1), now, now.plusHours(3), now.plusHours(6),
                        Duration.ofMinutes(40), StorageRequirement.AMBIENT, "Sealed", "Fresh", "Box",
                        "Kept sealed", false, false)).get(5, TimeUnit.SECONDS);
            }
        }
    }

    private static DatabaseAdapter temporaryDatabase() throws Exception {
        var constructor = DatabaseAdapter.class.getDeclaredConstructor(EntityManagerFactory.class);
        constructor.setAccessible(true);
        return constructor.newInstance(Persistence.createEntityManagerFactory("foodrescue", Map.of(
                "jakarta.persistence.jdbc.driver", "org.h2.Driver",
                "jakarta.persistence.jdbc.url", "jdbc:h2:mem:map_demo;NON_KEYWORDS=VALUE;DB_CLOSE_DELAY=-1",
                "jakarta.persistence.jdbc.user", "sa",
                "jakarta.persistence.jdbc.password", "",
                "hibernate.dialect", "org.hibernate.dialect.H2Dialect",
                "hibernate.hbm2ddl.auto", "create-drop")));
    }
}
