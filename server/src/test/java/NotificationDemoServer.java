import com.foodrescue.common.*;
import com.foodrescue.common.enums.AccountStatus;
import com.foodrescue.server.persistence.DatabaseAdapter;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.Persistence;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * DEV-07 + DEV-08 demo server: the real FoodRescueServer on port 3000, but with a temporary
 * H2 database instead of MySQL, already filled with approved sample accounts.
 * Run this main in IntelliJ, then start ClientApp several times and log in with the accounts
 * printed below. Everything is deleted when the server stops.
 */
public final class NotificationDemoServer {

    private static final int PORT = 3000;

    public static void main(String[] args) throws Exception {
        try (DatabaseAdapter database = temporaryDatabase()) {
            LocalDateTime now = LocalDateTime.now().withNano(0);
            Location pickup = new Location(32.8, 34.99, null, "Sample Restaurant");

            Volunteer volunteer1 = new Volunteer(UUID.randomUUID(), "volunteer1@demo.org", DonationTestSession.HASH,
                    "Volunteer 1", now, now, null, null, AccountStatus.ACCEPTED, null, null);
            Volunteer volunteer2 = new Volunteer(UUID.randomUUID(), "volunteer2@demo.org", DonationTestSession.HASH,
                    "Volunteer 2", now, now, null, null, AccountStatus.ACCEPTED, null, null);
            database.execute(em -> {
                em.persist(volunteer1);
                em.persist(volunteer2);
                em.persist(new Organization(UUID.randomUUID(), "org1@demo.org", DonationTestSession.HASH,
                        "Organization 1", now, now, null, null, AccountStatus.ACCEPTED,
                        new Location(32.81, 34.99, null, "Organization 1"), null, null, null,
                        new ArrayList<>(List.of(volunteer1, volunteer2))));
                em.persist(new Organization(UUID.randomUUID(), "org2@demo.org", DonationTestSession.HASH,
                        "Organization 2", now, now, null, null, AccountStatus.ACCEPTED,
                        new Location(32.82, 34.98, null, "Organization 2"), null, null, null, new ArrayList<>()));
                em.persist(new Restaurant(UUID.randomUUID(), "restaurant@demo.org", DonationTestSession.HASH,
                        "Sample Restaurant", now, now, null, null, AccountStatus.ACCEPTED, pickup,
                        new Menu(List.of(
                                new MenuItem(null, "Lentil soup", true, true, List.of(),
                                        List.of("Lentils", "Onions"), "Soup"),
                                new MenuItem(null, "Wholegrain rolls", true, true, List.of("Wheat"),
                                        List.of("Flour", "Yeast"), "Bakery")), true, true)));
                return null;
            });

            RequestDispatcher dispatcher = new RequestDispatcher(new MenuController(database),
                    new DonationController(() -> database), new IncidentController(), new SettingsController(),
                    new AdminController(), new AuthenticationController(database));

            try (FoodRescueServer server = new FoodRescueServer("0.0.0.0", PORT, dispatcher)) {
                server.listen();
                System.out.println();
                System.out.println("FoodRescue DEMO server is running on port " + PORT + " (temporary data, no MySQL).");
                System.out.println("Start ClientApp, connect to localhost : " + PORT
                        + " (other laptops: this computer's IP), then log in with:");
                System.out.println();
                for (String email : List.of("restaurant@demo.org", "org1@demo.org", "org2@demo.org",
                        "volunteer1@demo.org", "volunteer2@demo.org")) {
                    System.out.printf("   %-22s password: %s%n", email, DonationTestSession.PASSWORD);
                }
                System.out.println();
                System.out.println("Press the red Stop button in IntelliJ to stop the server.");
                Thread.currentThread().join();   // keep running until IntelliJ stops it
            }
        }
    }

    private static DatabaseAdapter temporaryDatabase() throws Exception {
        var constructor = DatabaseAdapter.class.getDeclaredConstructor(EntityManagerFactory.class);
        constructor.setAccessible(true);
        return constructor.newInstance(Persistence.createEntityManagerFactory("foodrescue", Map.of(
                "jakarta.persistence.jdbc.driver", "org.h2.Driver",
                "jakarta.persistence.jdbc.url", "jdbc:h2:mem:notification_demo;NON_KEYWORDS=VALUE;DB_CLOSE_DELAY=-1",
                "jakarta.persistence.jdbc.user", "sa",
                "jakarta.persistence.jdbc.password", "",
                "hibernate.dialect", "org.hibernate.dialect.H2Dialect",
                "hibernate.hbm2ddl.auto", "create-drop")));
    }
}
