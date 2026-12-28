import com.foodrescue.client.DonationClient;
import com.foodrescue.client.FoodRescueClient;
import com.foodrescue.common.*;
import com.foodrescue.common.communication.AuthenticatedPayload;
import com.foodrescue.common.communication.CreateDonationRequest;
import com.foodrescue.common.communication.PickupLocation;
import com.foodrescue.common.communication.Request;
import com.foodrescue.common.communication.RequestType;
import com.foodrescue.common.enums.AssignmentMode;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import com.foodrescue.common.communication.DonationSearch;
import com.foodrescue.common.communication.DonationSearch.Mode;
import com.foodrescue.common.communication.DonationSearch.Sort;
import com.foodrescue.common.communication.DonationSummary;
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
        return database.create(new Restaurant(null, UUID.randomUUID() + "@example.org", DonationTestSession.HASH, "Cafe",
                now, now, null, null, status, new Location(32.8, 35, null, "Cafe"), menu));
    }

    @BeforeEach
    void prepareDraft() {
        database.execute(em -> {
            em.createQuery("delete from DonationItem").executeUpdate();
            em.createQuery("delete from Donation").executeUpdate();
            return null;
        });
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

    private FoodRescueServer startServer() throws Exception {
        var dispatcher = new RequestDispatcher(new MenuController(), controller, new IncidentController(),
                new SettingsController(), new AdminController(), new AuthenticationController(database));
        var server = new FoodRescueServer("127.0.0.1", 0, dispatcher);
        server.listen();
        return server;
    }

    private CreateDonationRequest publication(UUID menuItem, int quantity, PickupLocation pickup) {
        return new CreateDonationRequest(owner.getId(),
                List.of(new CreateDonationRequest.Selection(menuItem, quantity, 0.5)), pickup,
                AssignmentMode.OPEN_VOLUNTEER, now.minusHours(1), now, now.plusHours(2), now.plusHours(5),
                Duration.ofMinutes(30), StorageRequirement.AMBIENT, "Sealed", "Fresh", "Box",
                "Kept sealed", true, false);
    }

    @Test
    @Timeout(30)
    void restaurantPublishesAndAnotherClientDiscoversAndReadsSnapshot() throws Exception {
        UUID organization = organization(AccountStatus.ACCEPTED, OrganizationPreferences.unrestricted(), null).getId();
        try (var server = startServer();
             var restaurant = new FoodRescueClient("127.0.0.1", server.getPort());
             var charity = new FoodRescueClient("127.0.0.1", server.getPort())) {
            restaurant.connect();
            charity.connect();
            var publisher = DonationTestSession.client(restaurant, owner.getEmail());
            var reader = DonationTestSession.client(charity, database.read(Organization.class, organization).getEmail());
            var option = publisher.menu(owner.getId()).get(5, TimeUnit.SECONDS).getFirst();
            assertEquals(itemId, option.menuItemId());
            assertEquals(List.of("Wheat"), option.allergens());
            var query = new DonationSearch(organization, Mode.MATCHING);
            assertTrue(reader.discover(query).get(5, TimeUnit.SECONDS).isEmpty());

            var pickup = new PickupLocation(32.8, 35, "Side door", "1 Main", "Haifa", null, null, "Israel");
            var saved = publisher.create(publication(option.menuItemId(), 3, pickup)).get(5, TimeUnit.SECONDS);
            assertEquals(DonationStatus.AVAILABLE, saved.status());
            assertEquals(owner.getId(), saved.restaurantId());
            assertEquals(1.5, saved.totalWeightKg());
            for (Mode mode : Mode.values()) {
                var rows = reader.discover(new DonationSearch(organization, mode)).get(5, TimeUnit.SECONDS);
                assertEquals(1, rows.size());
                assertEquals(saved.donationId(), rows.getFirst().donationId());
                assertTrue(rows.getFirst().matches());
            }
            var details = reader.details(saved.donationId()).get(5, TimeUnit.SECONDS);
            assertEquals(saved.items(), details.items());
            assertEquals(option, details.items().getFirst().food());
            assertEquals(pickup, details.pickup());
            assertEquals(Duration.ofMinutes(30), details.maxDeliveryDuration());
            assertEquals(AssignmentMode.OPEN_VOLUNTEER, details.assignmentMode());
            assertEquals("Kept sealed", details.handlingDeclaration());
            assertTrue(details.bringContainers());
            assertFalse(details.returnContainers());
            var otherOrganization = new DonationSearch(approved(), Mode.ALL);
            assertThrows(ExecutionException.class, () -> reader.discover(otherOrganization).get(5, TimeUnit.SECONDS));
            assertThrows(ExecutionException.class, () -> publisher.menu(UUID.randomUUID()).get(5, TimeUnit.SECONDS));
            assertThrows(ExecutionException.class, () -> reader.create(publication(itemId, 1, null)).get(5, TimeUnit.SECONDS));
            assertFalse(publisher.requestOpenReservation(saved.donationId()).get(5, TimeUnit.SECONDS).isSuccess());
            assertEquals(DonationStatus.PENDING_ASSIGNMENT,
                    reader.requestOpenReservation(saved.donationId()).get(5, TimeUnit.SECONDS).getPayload());
            assertTrue(reader.discover(query).get(5, TimeUnit.SECONDS).isEmpty());
            assertEquals(saved.donationId(), reader.workspace().get(5, TimeUnit.SECONDS).jobs().getFirst().id());
        }
    }

    @Test
    @Timeout(30)
    void badMessagesAreCorrelatedAndDoNotBreakTheSocketOrPersistData() throws Exception {
        UUID otherRestaurant = restaurant(AccountStatus.ACCEPTED).getId();
        try (var server = startServer(); var client = new FoodRescueClient("127.0.0.1", server.getPort())) {
            client.connect();
            UUID token = DonationTestSession.login(client, owner.getEmail());
            String permissionError = "You do not have permission to perform this operation.";
            for (var testCase : List.of(
                    Map.entry(new Request(RequestType.CREATE_DONATION, "wrong type"), "Invalid request payload."),
                    Map.entry(new Request(RequestType.CREATE_DONATION, publication(itemId, 0, null)), "Quantity must be positive"),
                    Map.entry(new Request(RequestType.CREATE_DONATION, publication(UUID.randomUUID(), 1, null)),
                            "Duplicate item or item outside the restaurant menu"),
                    Map.entry(new Request(RequestType.GET_DONATION, UUID.randomUUID()), permissionError),
                    Map.entry(new Request(RequestType.GET_DONATIONS, new DonationSearch(owner.getId(), Mode.ALL)),
                            permissionError),
                    Map.entry(new Request(RequestType.GET_DONATION_MENU, otherRestaurant), permissionError))) {
                var request = testCase.getKey();
                var response = client.send(request).get(5, TimeUnit.SECONDS);
                assertEquals(request.getRequestId(), response.getRequestId());
                assertFalse(response.isSuccess());
                assertNull(response.getPayload());
                assertEquals("Invalid request payload.", response.getError());

                // Retry with a valid session so malformed input and cross-account requests
                // must also be rejected after the outer authentication check.
                var signed = new Request(request.getType(), new AuthenticatedPayload(token, request.getPayload()));
                var rejected = client.send(signed).get(5, TimeUnit.SECONDS);
                assertEquals(signed.getRequestId(), rejected.getRequestId());
                assertFalse(rejected.isSuccess());
                assertNull(rejected.getPayload());
                assertEquals(testCase.getValue(), rejected.getError());
            }
            var api = new DonationClient(client, token);
            assertThrows(ExecutionException.class, () -> api.details(UUID.randomUUID()).get(5, TimeUnit.SECONDS));
            assertTrue(database.readAll(Donation.class).isEmpty());
            assertTrue(database.readAll(DonationItem.class).isEmpty());
            var saved = api.create(publication(itemId, 1, null)).get(5, TimeUnit.SECONDS);
            assertEquals("Cafe", saved.pickup().label());
            assertEquals(1, database.readAll(Donation.class).size());
        }
    }

    private void assertRejected() {
        int donations = database.readAll(Donation.class).size();
        int items = database.readAll(DonationItem.class).size();
        assertThrows(IllegalArgumentException.class, () -> controller.createDonation(draft));
        assertEquals(donations, database.readAll(Donation.class).size());
        assertEquals(items, database.readAll(DonationItem.class).size());
    }

    @Test
    @Timeout(30)
    void discoveredDonationsCarryPickupCoordinatesForTheMap() throws Exception {
        UUID organization = approved();
        try (var server = startServer();
             var connection = new FoodRescueClient("127.0.0.1", server.getPort());
             var charity = new FoodRescueClient("127.0.0.1", server.getPort())) {
            connection.connect();
            charity.connect();
            var publisher = DonationTestSession.client(connection, owner.getEmail());
            var reader = DonationTestSession.client(charity, database.read(Organization.class, organization).getEmail());
            var pickup = new PickupLocation(32.7940, 34.9896, "Back door", "1 Main", "Haifa", null, null, "Israel");
            var mapped = publisher.create(publication(itemId, 1, pickup)).get(5, TimeUnit.SECONDS);
            var unmapped = publisher.create(publication(itemId, 1, PickupLocation.addressOnly("Side door")))
                    .get(5, TimeUnit.SECONDS);

            var rows = reader.discover(new DonationSearch(organization, Mode.ALL)).get(5, TimeUnit.SECONDS);
            var withPoint = rows.stream().filter(r -> r.donationId().equals(mapped.donationId())).findFirst().orElseThrow();
            assertTrue(withPoint.hasPickupCoordinates());
            assertEquals(32.7940, withPoint.pickupLatitude(), 1e-9);
            assertEquals(34.9896, withPoint.pickupLongitude(), 1e-9);
            var without = rows.stream().filter(r -> r.donationId().equals(unmapped.donationId())).findFirst().orElseThrow();
            assertFalse(without.hasPickupCoordinates());
        }
    }

    @Test
    @Timeout(30)
    void restaurantCanPublishAndOrganizationCanFindDonationsWithAddressOnlyPickup() throws Exception {
        database.execute(em -> {
            Restaurant restaurant = em.find(Restaurant.class, owner.getId());
            restaurant.setLocation(null);
            restaurant.setAddress(new Address("1 Main", "Haifa", null, null, "Israel"));
            return null;
        });

        UUID organization = approved();
        try (var server = startServer();
             var connection = new FoodRescueClient("127.0.0.1", server.getPort());
             var charity = new FoodRescueClient("127.0.0.1", server.getPort())) {
            connection.connect();
            charity.connect();
            var publisher = DonationTestSession.client(connection, owner.getEmail());
            var reader = DonationTestSession.client(charity, database.read(Organization.class, organization).getEmail());
            var registered = publisher.create(publication(itemId, 1, null)).get(5, TimeUnit.SECONDS);
            assertEquals("1 Main", registered.pickup().street());
            assertFalse(registered.pickup().hasCoordinates());

            var pickup = PickupLocation.addressOnly("Side door");
            var saved = publisher.create(publication(itemId, 1, pickup)).get(5, TimeUnit.SECONDS);
            assertEquals(pickup, reader.details(saved.donationId()).get(5, TimeUnit.SECONDS).pickup());
            var results = reader.discover(new DonationSearch(organization, Mode.MATCHING)).get(5, TimeUnit.SECONDS);
            assertEquals(2, results.size());
            assertTrue(results.stream().allMatch(row -> row.distanceKm() == null));
            assertEquals(List.of("1 Main", "Side door"), results.stream().map(DonationSummary::pickupLabel).sorted().toList());
        }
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

    private Organization organization(AccountStatus status, OrganizationPreferences preferences, Storage storage) {
        return database.create(new Organization(null, UUID.randomUUID() + "@example.org", DonationTestSession.HASH, "Charity",
                now, now, null, null, status, new Location(32.8, 35, null, "Centre"), storage,
                preferences, null, new java.util.ArrayList<>()));
    }

    private UUID approved() {
        return organization(AccountStatus.ACCEPTED, new OrganizationPreferences(null, null, false, false, 5, null),
                new Storage(null, 20, 1, true, true, 4)).getId();
    }

    @Test
    void discoveryRequiresApprovedOrganization() {
        UUID blocked = organization(AccountStatus.BLOCKED, null, null).getId();
        for (UUID id : List.of(blocked, owner.getId(), UUID.randomUUID())) {
            assertThrows(IllegalArgumentException.class, () -> controller.discoverDonations(new DonationSearch(id, Mode.ALL)));
        }
    }

    @Test
    void noStorageOrPreferencesAllowsDiscoveryAndReservationWithoutPickupLocation() {
        database.execute(em -> {
            em.find(Restaurant.class, owner.getId()).setLocation(null);
            return null;
        });
        UUID org = organization(AccountStatus.ACCEPTED, null, null).getId();
        UUID id = controller.createDonation(draft).getId();
        assertNull(controller.getDonation(id).getPickupLocation());
        for (Mode mode : Mode.values()) {
            var row = controller.discoverDonations(new DonationSearch(org, mode)).getFirst();
            assertEquals(id, row.donationId());
            assertTrue(row.eligible());
            assertNull(row.distanceKm());
        }
        for (var mode : List.of(AssignmentMode.ORGANIZATION_VOLUNTEER, AssignmentMode.OPEN_VOLUNTEER)) {
            assertEquals(DonationStatus.PENDING_ASSIGNMENT, controller.claimDonation(id, org, mode).getStatus());
            assertEquals(org, controller.getDonation(id).getOrganizationId());
            assertEquals(DonationStatus.AVAILABLE, controller.cancelDonation(id, org).getStatus());
        }
        assertEquals(DonationStatus.PENDING_ASSIGNMENT,
                controller.requestRestaurantDelivery(id, owner.getId(), org).getStatus());
        assertEquals(DonationStatus.RESERVED, controller.acceptRestaurantDelivery(id, org).getStatus());
    }

    @Test
    void missingStorageDoesNotOverrideExplicitDietaryRestrictions() {
        UUID org = organization(AccountStatus.ACCEPTED,
                new OrganizationPreferences(null, List.of("Wheat"), false, false, 0, null), null).getId();
        UUID id = controller.createDonation(draft).getId();
        var row = controller.discoverDonations(new DonationSearch(org, Mode.ALL)).getFirst();
        assertEquals(List.of("Excluded allergen: Wheat"), row.restrictions());
        assertThrows(IllegalArgumentException.class,
                () -> controller.claimDonation(id, org, AssignmentMode.OPEN_VOLUNTEER));
    }

    @Test
    void allModeExplainsRestrictionsAndMatchingModeOmitsThem() {
        UUID org = organization(AccountStatus.ACCEPTED,
                new OrganizationPreferences(List.of("Fruit"), List.of(" wheat "), false, true, 1, null),
                new Storage(null, 1, 0, false, false, 20)).getId();
        draft.setStorageRequirement(StorageRequirement.FROZEN);
        controller.createDonation(draft);
        var row = controller.discoverDonations(new DonationSearch(org, Mode.ALL)).getFirst();
        assertFalse(row.eligible());
        assertTrue(row.restrictions().containsAll(List.of("Halal requirement unmet", "Excluded allergen: Wheat",
                "Freezer required", "Insufficient storage capacity")));
        assertTrue(row.preferenceMismatches().contains("No preferred food category"));
        assertTrue(controller.discoverDonations(new DonationSearch(org, Mode.MATCHING)).isEmpty());
    }

    @Test
    void reservationRechecksEligibilityWhenStorageChangesAfterDiscovery() {
        UUID org = approved();
        UUID id = controller.createDonation(draft).getId();
        assertTrue(controller.discoverDonations(new DonationSearch(org, Mode.ALL)).getFirst().eligible());
        database.execute(em -> {
            em.find(Organization.class, org).getStorage().setCapacityKg(0);
            return null;
        });
        assertThrows(IllegalArgumentException.class,
                () -> controller.claimDonation(id, org, AssignmentMode.OPEN_VOLUNTEER));
        assertThrows(IllegalArgumentException.class,
                () -> controller.requestRestaurantDelivery(id, owner.getId(), org));
        assertEquals(DonationStatus.AVAILABLE, controller.getDonation(id).getStatus());
    }

    @Test
    void distanceMismatchAloneDoesNotBlockEligibility() {
        UUID org = approved();
        draft.setPickupLocation(new Location(33.8, 35, null, "Far"));
        controller.createDonation(draft);
        var row = controller.discoverDonations(new DonationSearch(org, Mode.ALL)).getFirst();
        assertTrue(row.eligible());
        assertFalse(row.matches());
        assertEquals(111.195, row.distanceKm(), 0.01);
        assertTrue(controller.discoverDonations(new DonationSearch(org, Mode.MATCHING)).isEmpty());
    }

    @Test
    void inactiveExpiredAndAssignedDonationsAreHiddenInBothModes() {
        UUID org = approved();
        for (DonationStatus status : DonationStatus.values()) {
            if (status == DonationStatus.AVAILABLE) continue;
            UUID id = controller.createDonation(draft).getId();
            database.execute(em -> { em.find(Donation.class, id).setStatus(status); return null; });
        }
        UUID late = controller.createDonation(draft).getId();
        UUID expired = controller.createDonation(draft).getId();
        UUID assigned = controller.createDonation(draft).getId();
        database.execute(em -> {
            em.find(Donation.class, late).setLatestPickupAt(now.minusMinutes(1));
            em.find(Donation.class, expired).setExpiresAt(now.minusMinutes(1));
            em.find(Donation.class, assigned).setOrganizationId(org);
            return null;
        });
        UUID visible = controller.createDonation(draft).getId();
        for (Mode mode : Mode.values()) {
            var rows = controller.discoverDonations(new DonationSearch(org, mode));
            assertEquals(List.of(visible), rows.stream().map(DonationSummary::donationId).toList());
        }
    }

    @Test
    void filtersAreInclusiveAndSortUsesTotalUnits() {
        UUID org = approved();
        UUID first = controller.createDonation(draft).getId();
        draft.getItems().getFirst().setQuantity(7);
        draft.setLatestPickupAt(now.plusHours(1));
        draft.setPickupLocation(new Location(33, 35, null, "Far"));
        UUID second = controller.createDonation(draft).getId();
        var filter = new DonationSearch(org, Mode.ALL, " bakery ", 0.0, 3L, 3L,
                now.plusHours(2), now.plusHours(2), Sort.CATEGORY, false);
        assertEquals(List.of(first), controller.discoverDonations(filter).stream().map(DonationSummary::donationId).toList());
        assertEquals(second, controller.discoverDonations(new DonationSearch(org, Mode.ALL)).getFirst().donationId());
        for (Sort sort : List.of(Sort.DISTANCE, Sort.QUANTITY)) {
            for (boolean desc : List.of(true, false)) {
                var query = new DonationSearch(org, Mode.ALL, null, null, null, null, null, null, sort, desc);
                assertEquals(desc ? second : first, controller.discoverDonations(query).getFirst().donationId());
            }
        }
    }

    @Test
    void categoryFilterAndSortAreCaseInsensitive() {
        UUID org = approved();
        UUID bread = controller.createDonation(draft).getId();
        database.execute(em -> { em.find(MenuItem.class, itemId).setCategory("apples"); return null; });
        UUID fruit = controller.createDonation(draft).getId();
        var query = new DonationSearch(org, Mode.MATCHING, null, null, null, null, null, null, Sort.CATEGORY, false);
        assertEquals(List.of(fruit, bread), controller.discoverDonations(query).stream().map(DonationSummary::donationId).toList());
        var filter = new DonationSearch(org, Mode.ALL, "APPLES", null, null, null, null, null, Sort.CATEGORY, true);
        assertEquals(List.of(fruit), controller.discoverDonations(filter).stream().map(DonationSummary::donationId).toList());
    }

    @Test
    void invalidSearchRangesAreRejected() {
        UUID id = UUID.randomUUID();
        assertThrows(IllegalArgumentException.class, () -> new DonationSearch(id, Mode.ALL, null,
                Double.NaN, null, null, null, null, Sort.DISTANCE, false));
        assertThrows(IllegalArgumentException.class, () -> new DonationSearch(id, Mode.ALL, null,
                null, 3L, 2L, null, null, Sort.QUANTITY, false));
        assertThrows(IllegalArgumentException.class, () -> new DonationSearch(id, Mode.ALL, null,
                null, null, null, now, now.minusDays(1), Sort.LATEST_PICKUP, false));
    }

    @Test
    void rejectsUnknownDonation() {
        assertThrows(IllegalArgumentException.class, () -> controller.getDonation(UUID.randomUUID()));
    }
}
