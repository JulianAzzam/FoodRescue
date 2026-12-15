import com.foodrescue.common.*;
import com.foodrescue.common.enums.AccountStatus;
import com.foodrescue.common.enums.DonationStatus;
import com.foodrescue.common.enums.StorageRequirement;
import com.foodrescue.server.persistence.DatabaseAdapter;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.Persistence;
import org.junit.jupiter.api.*;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class DonationControllerIntegrationTest {
    private static DatabaseAdapter database;
    private final DonationController controller = new DonationController(() -> database);
    private final LocalDateTime now = LocalDateTime.now().withNano(0);
    private Restaurant owner;
    private Donation draft;
    private UUID itemId;

    @BeforeAll
    static void openDatabase() throws Exception {
        // Isolate the test from the shared singleton and any configured MySQL database.
        var constructor = DatabaseAdapter.class.getDeclaredConstructor(EntityManagerFactory.class);
        constructor.setAccessible(true);
        database = constructor.newInstance(Persistence.createEntityManagerFactory("foodrescue", Map.of(
                "jakarta.persistence.jdbc.driver", "org.h2.Driver",
                "jakarta.persistence.jdbc.url", "jdbc:h2:mem:" + UUID.randomUUID() + ";NON_KEYWORDS=VALUE",
                "jakarta.persistence.jdbc.user", "sa",
                "jakarta.persistence.jdbc.password", "",
                "hibernate.hbm2ddl.auto", "create-drop")));
    }

    @AfterAll
    static void closeDatabase() {
        if (database != null) database.close();
    }

    private Restaurant restaurant(AccountStatus status) {
        MenuItem item = new MenuItem(null, "Bread", true, false, List.of("Wheat"), List.of("Flour"), "Bakery");
        Menu menu = new Menu(List.of(item), true, false);
        return database.create(new Restaurant(null, UUID.randomUUID() + "@example.org", null, "Cafe",
                now, now, null, null, status, new Location(32.8, 35, null, "Cafe"), menu));
    }

    @BeforeEach
    void prepareDraft() {
        owner = restaurant(AccountStatus.ACCEPTED);
        itemId = owner.getMenu().getItems().getFirst().getId();
        draft = Donation.draft(owner.getId());
        draft.addItem(DonationItem.selection(itemId, 3, 0.5));
        draft.setLatestPickupAt(now.plusHours(2));
        draft.setExpiresAt(now.plusHours(5));
        draft.setMaxDeliveryDuration(Duration.ofMinutes(30));
        draft.setFoodCondition("Sealed");
        draft.setFreshness("Fresh");
        draft.setStorageRequirement(StorageRequirement.AMBIENT);
        draft.setPackaging("Box");
        draft.setHandlingDeclaration("Kept sealed");
        draft.setBringContainers(true);
    }

    @Test
    void publicationPersistsAnIndependentSnapshotAndServerOwnedState() {
        UUID fakeId = UUID.randomUUID();
        draft.setId(fakeId);
        draft.setOrganizationId(fakeId);
        draft.setVolunteerId(fakeId);
        draft.setStatus(DonationStatus.DELIVERED);
        draft.getItems().getFirst().setName("Wrong name");
        Donation saved = controller.createDonation(draft);
        assertNotNull(saved.getId());
        assertNotEquals(fakeId, saved.getId());
        database.execute(em -> {
            MenuItem original = em.find(MenuItem.class, itemId);
            original.setName("Changed");
            original.getAllergens().clear();
            return null;
        });
        Donation loaded = controller.getDonation(saved.getId());
        assertEquals(owner.getId(), loaded.getRestaurantId());
        assertEquals(DonationStatus.AVAILABLE, loaded.getStatus());
        assertNull(loaded.getOrganizationId());
        assertNull(loaded.getVolunteerId());
        assertNotNull(loaded.getCreatedAt());
        assertEquals(loaded.getCreatedAt(), loaded.getUpdatedAt());
        assertEquals("Cafe", loaded.getPickupLocation().getLabel());
        assertEquals(draft.getLatestPickupAt(), loaded.getLatestPickupAt());
        assertEquals(draft.getMaxDeliveryDuration(), loaded.getMaxDeliveryDuration());
        assertEquals(StorageRequirement.AMBIENT, loaded.getStorageRequirement());
        assertEquals("Kept sealed", loaded.getHandlingDeclaration());
        assertTrue(loaded.getBringContainers());
        assertEquals(1.5, loaded.totalWeightKg());
        DonationItem item = loaded.getItems().getFirst();
        assertEquals(itemId, item.getSourceMenuItemId());
        assertNotEquals(itemId, item.getId());
        assertEquals("Bread", item.getName());
        assertEquals("Bakery", item.getCategory());
        assertEquals(List.of("Wheat"), item.getAllergens());
        assertEquals(List.of("Flour"), item.getIngredients());
    }

    private void assertRejected() {
        int donations = database.readAll(Donation.class).size();
        int items = database.readAll(DonationItem.class).size();
        assertThrows(IllegalArgumentException.class, () -> controller.createDonation(draft));
        assertEquals(donations, database.readAll(Donation.class).size());
        assertEquals(items, database.readAll(DonationItem.class).size());
    }

    @Test
    void rejectsUnknownAndUnapprovedRestaurants() {
        draft.setRestaurantId(UUID.randomUUID());
        assertRejected();
        for (AccountStatus status : List.of(AccountStatus.BLOCKED, AccountStatus.IN_PROGRESS, AccountStatus.REJECTED)) {
            Restaurant other = restaurant(status);
            draft.setRestaurantId(other.getId());
            draft.setItems(List.of(DonationItem.selection(other.getMenu().getItems().getFirst().getId(), 1, 1)));
            assertRejected();
        }
    }

    @Test
    void rejectsForeignItemAfterValidItemWithoutPartialWrites() {
        Restaurant other = restaurant(AccountStatus.ACCEPTED);
        draft.addItem(DonationItem.selection(other.getMenu().getItems().getFirst().getId(), 2, 1));
        assertRejected();
    }

    @Test
    void rejectsRepeatedOrEmptySelections() {
        draft.addItem(DonationItem.selection(itemId, 1, 1));
        assertRejected();
        draft.setItems(List.of());
        assertRejected();
    }

    @Test
    void rejectsInvalidTiming() {
        draft.setLatestPickupAt(now.minusHours(1));
        assertRejected();
        draft.setLatestPickupAt(now.plusHours(6));
        assertRejected();
        draft.setLatestPickupAt(now.plusHours(2));
        draft.setEarliestPickupAt(now.plusHours(3));
        assertRejected();
        draft.setEarliestPickupAt(null);
        draft.setMaxDeliveryDuration(Duration.ZERO);
        assertRejected();
    }

    @Test
    void rejectsIncompleteFoodDetailsOrInvalidLocation() {
        draft.setStorageRequirement(null);
        assertRejected();
        draft.setStorageRequirement(StorageRequirement.FROZEN);
        draft.setPackaging(" ");
        assertRejected();
        draft.setPackaging("Box");
        draft.setPickupLocation(new Location(Double.NaN, 0, null, null));
        assertRejected();
    }

    @Test
    void rejectsUnknownDonation() {
        assertThrows(IllegalArgumentException.class, () -> controller.getDonation(UUID.randomUUID()));
    }
}
