package com.foodrescue.server.persistence;

import com.foodrescue.common.Incident;
import com.foodrescue.common.Admin;
import com.foodrescue.common.AdministrativeDecision;
import com.foodrescue.common.AdministrativeDecision.Action;
import com.foodrescue.server.service.FoodSafetyService;
import com.foodrescue.common.TransportHandover;
import com.foodrescue.common.Location;
import com.foodrescue.common.DonationItem;
import com.foodrescue.common.enums.IncidentType;
import com.foodrescue.server.persistence.DatabaseAdapter;
import com.foodrescue.common.Donation;
import com.foodrescue.common.Volunteer;
import com.foodrescue.common.Restaurant;
import com.foodrescue.common.Organization;
import com.foodrescue.common.OrganizationPreferences;
import com.foodrescue.common.enums.AccountStatus;
import com.foodrescue.common.enums.DonationStatus;
import com.foodrescue.server.service.TransportationIncidentService;
import java.time.Duration;

import java.time.LocalDateTime;
import com.foodrescue.common.Menu;
import com.foodrescue.common.MenuItem;
import com.foodrescue.common.Storage;
import com.foodrescue.common.Vehicle;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.EntityTransaction;
import jakarta.persistence.LockModeType;
import jakarta.persistence.Persistence;
import jakarta.persistence.PersistenceException;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

@Timeout(45)
class DatabaseAdapterIntegrationTest {
    private static DatabaseAdapter database;
    private static EntityManagerFactory factory;
    private static final AtomicInteger factoryCreations = new AtomicInteger();
    private static final List<DatabaseAdapter> initialInstances = new ArrayList<>();

    @BeforeAll
    static void initializeConcurrently() throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(8)) {
            var requests = new ArrayList<java.util.concurrent.Future<DatabaseAdapter>>();
            for (int index = 0; index < 8; index++) {
                requests.add(executor.submit(() -> {
                    await(start);
                    return DatabaseAdapter.getInstance(() -> {
                        factoryCreations.incrementAndGet();
                        factory = Persistence.createEntityManagerFactory("foodrescue", Map.of(
                                "jakarta.persistence.jdbc.driver", "org.h2.Driver",
                                "jakarta.persistence.jdbc.url",
                                "jdbc:h2:mem:foodrescue_adapter_" + UUID.randomUUID() + ";NON_KEYWORDS=VALUE",
                                "jakarta.persistence.jdbc.user", "sa",
                                "jakarta.persistence.jdbc.password", "",
                                "hibernate.dialect", "org.hibernate.dialect.H2Dialect",
                                "hibernate.hbm2ddl.auto", "create-drop",
                                "hibernate.connection.pool_size", "12"));
                        return factory;
                    });
                }));
            }
            start.countDown();
            for (var request : requests) {
                initialInstances.add(request.get(40, TimeUnit.SECONDS));
            }
        }
        database = initialInstances.getFirst();
    }

    @BeforeEach
    void clearTestData() {
        database.execute(entityManager -> {
            entityManager.createQuery("delete from AdministrativeDecision").executeUpdate();
            entityManager.createQuery("delete from Admin").executeUpdate();
            entityManager.createQuery("delete from TransportHandover").executeUpdate();
            entityManager.createQuery("delete from DonationItem").executeUpdate();
            entityManager.createQuery("delete from Incident").executeUpdate();
            entityManager.createQuery("delete from Donation").executeUpdate();
            entityManager.createQuery("delete from MenuItem").executeUpdate();
            entityManager.createQuery("delete from Menu").executeUpdate();
            entityManager.createQuery("delete from Volunteer").executeUpdate();
            entityManager.createQuery("delete from Vehicle").executeUpdate();
            entityManager.createQuery("delete from Storage").executeUpdate();
            return null;
        });
    }

    @Test
    void createsAndRetrievesIncident() {
        UUID donationId = UUID.randomUUID();
        UUID reporterId = UUID.randomUUID();

        LocalDateTime reportedAt = LocalDateTime.of(
                2026, 12, 16, 14, 0
        );

        Incident incident = new Incident(
                donationId,
                reporterId,
                IncidentType.TRANSPORTATION,
                "Vehicle breakdown",
                "Volunteer cannot continue transportation.",
                reportedAt
        );

        database.create(incident);

        assertNotNull(incident.getId());

        Incident retrieved = database.read(
                Incident.class, incident.getId()
        );

        assertNotNull(retrieved);
        assertNotSame(incident, retrieved);

        assertEquals(incident.getId(), retrieved.getId());
        assertEquals(donationId, retrieved.getDonationId());
        assertEquals(reporterId, retrieved.getReporterId());
        assertEquals(IncidentType.TRANSPORTATION, retrieved.getType());
        assertEquals("Vehicle breakdown", retrieved.getProblemType());
        assertEquals(
                "Volunteer cannot continue transportation.",
                retrieved.getDescription()
        );
        assertEquals(reportedAt, retrieved.getReportedAt());
    }

    @Test
    void singletonInitializationCreatesOneFactoryAcrossThreads() {
        assertEquals(1, factoryCreations.get());
        initialInstances.forEach(adapter -> assertSame(database, adapter));
        assertSame(database, DatabaseAdapter.getInstance());
    }

    @Test
    void transportationIncidentSuspendsDonation() {

        LocalDateTime pickupAt =
                LocalDateTime.now().minusMinutes(15).withNano(0);

        Donation donation = createTestDonation(
                DonationStatus.IN_TRANSIT,
                pickupAt
        );

        TransportationIncidentService service =
                new TransportationIncidentService(database);

        Incident incident = service.reportTransportationIncident(
                donation.getId(),
                donation.getVolunteerId(),
                "Vehicle breakdown", roadside, null
        );

        Donation updated = database.read(
                Donation.class, donation.getId()
        );

        assertEquals(DonationStatus.ON_HOLD, updated.getStatus());

        assertEquals(pickupAt, updated.getOriginalPickupAt());

        assertEquals(
                donation.getVolunteerId(),
                updated.getVolunteerId()
        );

        assertNotNull(database.read(
                Incident.class, incident.getId()
        ));

        assertEquals(IncidentType.TRANSPORTATION, incident.getType());
        assertEquals("Vehicle breakdown", incident.getDescription());
    }

    @Test
    void rejectsUnauthorizedTransportationReporter() {

        Donation donation = createTestDonation(
                DonationStatus.IN_TRANSIT,
                LocalDateTime.now().minusMinutes(15)
        );

        TransportationIncidentService service =
                new TransportationIncidentService(database);

        assertThrows(IllegalArgumentException.class, () ->
                service.reportTransportationIncident(
                        donation.getId(),
                        UUID.randomUUID(),
                        "Vehicle breakdown", roadside, null
                )
        );

        assertEquals(
                DonationStatus.IN_TRANSIT,
                database.read(Donation.class, donation.getId()).getStatus()
        );

        assertTrue(database.readAll(Incident.class).isEmpty());
    }

    @Test
    void rejectsIncidentForNonexistentDonation() {

        TransportationIncidentService service =
                new TransportationIncidentService(database);

        assertThrows(IllegalArgumentException.class, () ->
                service.reportTransportationIncident(
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        "Vehicle breakdown", roadside, null
                )
        );

        assertTrue(database.readAll(Incident.class).isEmpty());
    }

    @Test
    void rejectsTransportationIncidentForInvalidStates() {

        TransportationIncidentService service =
                new TransportationIncidentService(database);

        for (DonationStatus status : DonationStatus.values()) {

            if (status == DonationStatus.IN_TRANSIT) {
                continue;
            }

            Donation donation = createTestDonation(
                    status,
                    LocalDateTime.now().minusMinutes(15)
            );

            assertThrows(IllegalStateException.class, () ->
                    service.reportTransportationIncident(
                            donation.getId(),
                            donation.getVolunteerId(),
                            "Vehicle breakdown", roadside, null
                    )
            );

            assertEquals(
                    status,
                    database.read(
                            Donation.class, donation.getId()
                    ).getStatus()
            );
        }

        assertTrue(database.readAll(Incident.class).isEmpty());
    }

    @Test
    void rejectsEmptyTransportationIncidentDescription() {

        Donation donation = createTestDonation(
                DonationStatus.IN_TRANSIT,
                LocalDateTime.now().minusMinutes(15)
        );

        TransportationIncidentService service =
                new TransportationIncidentService(database);

        assertThrows(IllegalArgumentException.class, () ->
                service.reportTransportationIncident(
                        donation.getId(),
                        donation.getVolunteerId(),
                        "   ", roadside, null
                )
        );

        assertEquals(
                DonationStatus.IN_TRANSIT,
                database.read(Donation.class, donation.getId()).getStatus()
        );

        assertTrue(database.readAll(Incident.class).isEmpty());
    }

    @Test
    void rejectsTransportationIncidentAfterDeadline() {

        Donation donation = createTestDonation(
                DonationStatus.IN_TRANSIT,
                LocalDateTime.now().minusHours(3)
        );

        TransportationIncidentService service =
                new TransportationIncidentService(database);

        assertThrows(IllegalStateException.class, () ->
                service.reportTransportationIncident(
                        donation.getId(),
                        donation.getVolunteerId(),
                        "Vehicle breakdown", roadside, null
                )
        );

        assertTrue(database.readAll(Incident.class).isEmpty());
    }

    @Test
    void rejectsDuplicateTransportationIncident() {

        Donation donation = createTestDonation(
                DonationStatus.IN_TRANSIT,
                LocalDateTime.now().minusMinutes(15)
        );

        TransportationIncidentService service =
                new TransportationIncidentService(database);

        service.reportTransportationIncident(
                donation.getId(),
                donation.getVolunteerId(),
                "Vehicle breakdown", roadside, null
        );

        assertThrows(IllegalStateException.class, () ->
                service.reportTransportationIncident(
                        donation.getId(),
                        donation.getVolunteerId(),
                        "Second report", roadside, null
                )
        );

        assertEquals(1, database.readAll(Incident.class).size());

        assertEquals(
                DonationStatus.ON_HOLD,
                database.read(Donation.class, donation.getId()).getStatus()
        );
    }

    @Test
    void createsReadsUpdatesAndDeletesEntities() {
        Vehicle vehicle = vehicle();
        assertSame(vehicle, database.create(vehicle));
        assertNotNull(vehicle.getId());
        assertEquals(4, vehicle.getId().version());
        assertEquals("Van", database.read(Vehicle.class, vehicle.getId()).getType());
        vehicle.setType("Truck");
        Vehicle merged = database.update(vehicle);
        assertNotSame(vehicle, merged);
        assertEquals("Truck", merged.getType());
        assertEquals("Truck", database.read(Vehicle.class, vehicle.getId()).getType());
        assertTrue(database.delete(Vehicle.class, vehicle.getId()));
        assertNull(database.read(Vehicle.class, vehicle.getId()));
        assertFalse(database.delete(Vehicle.class, vehicle.getId()));
    }

    @Test
    void readsAllWithCriteriaAndHandlesEmptyResults() {
        assertTrue(database.readAll(Vehicle.class).isEmpty());
        Vehicle first = database.create(vehicle());
        Vehicle second = database.create(vehicle());
        assertEquals(new HashSet<>(List.of(first.getId(), second.getId())),
                new HashSet<>(database.readAll(Vehicle.class).stream().map(Vehicle::getId).toList()));
        assertNull(database.read(Storage.class, UUID.randomUUID()));
        assertFalse(database.delete(Storage.class, UUID.randomUUID()));
    }

    @Test
    void worksWithAnotherMappedEntityAndPreservesAssignedIds() {
        UUID id = UUID.randomUUID();
        Storage storage = new Storage(id, 100, 0, true, false, 4);
        database.create(storage);
        assertEquals(id, storage.getId());
        assertEquals(100, database.read(Storage.class, id).getCapacityKg());
        assertEquals(1, database.readAll(Storage.class).size());
        assertTrue(database.delete(Storage.class, id));
    }

    @Test
    void rollsBackFlushedChangesAndPreservesTheOriginalException() {
        Vehicle first = vehicle();
        Vehicle second = vehicle();
        IllegalStateException failure = new IllegalStateException("Test operation failed");
        AtomicReference<EntityManager> manager = new AtomicReference<>();
        AtomicReference<EntityTransaction> transaction = new AtomicReference<>();
        assertSame(failure, assertThrows(IllegalStateException.class, () -> database.execute(entityManager -> {
            manager.set(entityManager);
            transaction.set(entityManager.getTransaction());
            entityManager.persist(first);
            entityManager.persist(second);
            entityManager.flush();
            throw failure;
        })));
        assertFalse(manager.get().isOpen());
        assertFalse(transaction.get().isActive());
        assertTrue(database.readAll(Vehicle.class).isEmpty());
    }

    @Test
    void commitsMultipleOperationsInOneTransaction() {
        Vehicle first = vehicle();
        Storage second = new Storage(null, 150, 0, false, false, 20);
        database.execute(entityManager -> {
            entityManager.persist(first);
            entityManager.persist(second);
            return null;
        });
        assertNotNull(database.read(Vehicle.class, first.getId()));
        assertNotNull(database.read(Storage.class, second.getId()));
    }

    @Test
    void databaseConstraintFailureRollsBackEveryWrite() {
        Vehicle first = vehicle();
        Vehicle second = vehicle();
        second.setLicensePlate(first.getLicensePlate());
        assertThrows(PersistenceException.class, () -> database.execute(entityManager -> {
            entityManager.persist(first);
            entityManager.persist(second);
            entityManager.flush();
            return null;
        }));
        assertTrue(database.readAll(Vehicle.class).isEmpty());
    }

    @Test
    void supportsParameterizedQueriesCriteriaAndLocking() {
        Vehicle vehicle = database.create(vehicle());
        database.execute(entityManager -> {
            List<Vehicle> matches = entityManager.createQuery(
                            "select vehicle from Vehicle vehicle where vehicle.licensePlate = :plate", Vehicle.class)
                    .setParameter("plate", vehicle.getLicensePlate())
                    .getResultList();
            assertEquals(vehicle.getId(), matches.getFirst().getId());
            var builder = entityManager.getCriteriaBuilder();
            var query = builder.createQuery(Vehicle.class);
            var root = query.from(Vehicle.class);
            query.select(root).where(builder.equal(root.get("id"), vehicle.getId()));
            assertEquals(vehicle.getId(), entityManager.createQuery(query).getSingleResult().getId());
            Vehicle locked = entityManager.find(Vehicle.class, vehicle.getId(), LockModeType.PESSIMISTIC_WRITE);
            locked.setCapacityKg(300);
            return null;
        });
        assertEquals(300, database.read(Vehicle.class, vehicle.getId()).getCapacityKg());
    }

    @Test
    void closesManagersAndReturnsDetachedEntities() {
        Vehicle vehicle = database.create(vehicle());
        AtomicReference<EntityManager> manager = new AtomicReference<>();
        Vehicle result = database.execute(entityManager -> {
            manager.set(entityManager);
            assertTrue(entityManager.getTransaction().isActive());
            return entityManager.find(Vehicle.class, vehicle.getId());
        });
        assertFalse(manager.get().isOpen());
        boolean managed = database.execute(entityManager -> entityManager.contains(result));
        assertFalse(managed);
        result.setType("Detached change");
        assertEquals("Van", database.read(Vehicle.class, result.getId()).getType());
    }

    @Test
    void initializesLazyDataInsideTheCallback() {
        MenuItem item = new MenuItem(null, "Soup", false, false,
                new ArrayList<>(), new ArrayList<>(), "Starter");
        Menu menu = database.create(new Menu(List.of(item), false, false));
        List<String> names = database.execute(entityManager ->
                entityManager.find(Menu.class, menu.getId()).getItems().stream().map(MenuItem::getName).toList());
        assertEquals(List.of("Soup"), names);
    }

    @Test
    void concurrentOperationsUseIndependentManagersAndTransactions() throws Exception {
        int requestCount = 6;
        CountDownLatch entered = new CountDownLatch(requestCount);
        var managers = java.util.concurrent.ConcurrentHashMap.<EntityManager>newKeySet();
        var transactions = java.util.concurrent.ConcurrentHashMap.<EntityTransaction>newKeySet();
        try (var executor = Executors.newFixedThreadPool(requestCount)) {
            var requests = new ArrayList<java.util.concurrent.Future<UUID>>();
            for (int index = 0; index < requestCount; index++) {
                requests.add(executor.submit(() -> database.execute(entityManager -> {
                    managers.add(entityManager);
                    transactions.add(entityManager.getTransaction());
                    entered.countDown();
                    await(entered);
                    Vehicle vehicle = vehicle();
                    entityManager.persist(vehicle);
                    return vehicle.getId();
                })));
            }
            for (var request : requests) {
                assertNotNull(database.read(Vehicle.class, request.get(20, TimeUnit.SECONDS)));
            }
        }
        assertEquals(requestCount, managers.size());
        assertEquals(requestCount, transactions.size());
        managers.forEach(manager -> assertFalse(manager.isOpen()));
        assertEquals(requestCount, database.readAll(Vehicle.class).size());
    }

    @Test
    void rejectsNestedOperationsAndShutdownInsideCallbacks() {
        database.execute(entityManager -> {
            assertThrows(IllegalStateException.class, () -> database.readAll(Vehicle.class));
            assertThrows(IllegalStateException.class, database::close);
            return null;
        });
        assertTrue(factory.isOpen());
    }

    @AfterAll
    static void shutdownWaitsForActiveWorkAndRejectsLaterOperations() throws Exception {
        if (database == null) {
            return;
        }
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch closing = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var active = executor.submit(() -> database.execute(entityManager -> {
                entered.countDown();
                await(release);
                entityManager.persist(vehicle());
                return null;
            }));
            await(entered);
            var shutdown = executor.submit(() -> {
                closing.countDown();
                database.close();
            });
            await(closing);
            try {
                assertThrows(TimeoutException.class, () -> shutdown.get(200, TimeUnit.MILLISECONDS));
                assertTrue(factory.isOpen());
            } finally {
                release.countDown();
            }
            active.get(10, TimeUnit.SECONDS);
            shutdown.get(10, TimeUnit.SECONDS);
            assertFalse(factory.isOpen());
            assertThrows(IllegalStateException.class, () -> database.readAll(Vehicle.class));
            assertSame(database, DatabaseAdapter.getInstance());
            database.close();
        } finally {
            release.countDown();
            database.close();
        }
    }

    private TransportationIncidentService transport;
    private Donation trip;
    private UUID outgoing;
    private UUID owner;
    private UUID handover;
    private final Location roadside = new Location(32, 34, null, "Roadside");

    private void interruptTrip() {
        startTrip();
        transport.reportTransportationIncident(trip.getId(), outgoing, "Breakdown", roadside, null);
        handover = currentTrip().getTransportAttemptId();
    }

    private void startTrip() {
        transport = new TransportationIncidentService(database);
        trip = createTestDonation(DonationStatus.IN_TRANSIT, LocalDateTime.now().withNano(0));
        outgoing = trip.getVolunteerId();
        owner = trip.getOrganizationId();
        database.execute(em -> {
            Donation d = em.find(Donation.class, trip.getId());
            d.setPickupLocation(new Location(31, 35, null, "Restaurant"));
            d.addItem(new DonationItem(null, "Rice", false, false, null, null, 2, 5));
            return null;
        });
    }

    private UUID candidate(AccountStatus status, double capacity, boolean refrigerated) {
        return database.execute(em -> {
            LocalDateTime now = LocalDateTime.now();
            Volunteer v = new Volunteer(UUID.randomUUID(), UUID.randomUUID() + "@test.com",
                    "private", "Driver", now, now, null, null, status, null,
                    new Vehicle(null, "Van", capacity, refrigerated, UUID.randomUUID().toString()));
            em.persist(v);
            em.find(Organization.class, owner).getVolunteers().add(v);
            return v.getId();
        });
    }

    private UUID prepareHandover() {
        interruptTrip();
        return candidate(AccountStatus.ACCEPTED, 10, true);
    }

    private Donation currentTrip() {
        return database.read(Donation.class, trip.getId());
    }

    private TransportHandover currentHandover() {
        return database.read(TransportHandover.class, handover);
    }

    @Test
    void locationBelongsToOutgoingVolunteerAndPreservesPickup() {
        startTrip();
        assertThrows(IllegalArgumentException.class, () ->
                transport.reportTransportationIncident(trip.getId(), owner, "stop", roadside, null));
        assertThrows(IllegalArgumentException.class, () ->
                transport.reportTransportationIncident(trip.getId(), outgoing, "stop", new Location(Double.NaN, 0, null, null), null));
        assertThrows(IllegalArgumentException.class, () ->
                transport.reportTransportationIncident(trip.getId(), outgoing, "stop", null, null));
        assertTrue(database.readAll(TransportHandover.class).isEmpty());
        assertTrue(database.readAll(Incident.class).isEmpty());
        assertEquals(DonationStatus.IN_TRANSIT, currentTrip().getStatus());
        transport.reportTransportationIncident(trip.getId(), outgoing, "stop", roadside, null);
        handover = currentTrip().getTransportAttemptId();
        assertEquals("Roadside", currentHandover().getFoodLocation().getLabel());
        assertEquals("Restaurant", currentTrip().getPickupLocation().getLabel());
        assertEquals(trip.getOriginalPickupAt(), currentTrip().getOriginalPickupAt());
    }

    @Test
    void directAssignmentChecksOwnershipMembershipAndEquipment() {
        UUID selected = prepareHandover();
        UUID outsider = createTestDonation(DonationStatus.DELIVERED, LocalDateTime.now()).getVolunteerId();
        database.execute(em -> {
            em.find(Volunteer.class, outsider).setVehicle(
                    new Vehicle(null, "Van", 20, true, UUID.randomUUID().toString()));
            return null;
        });
        assertThrows(IllegalArgumentException.class, () ->
                transport.assignReplacement(handover, UUID.randomUUID(), selected, true));
        for (UUID invalid : List.of(outgoing, outsider, candidate(AccountStatus.BLOCKED, 20, true),
                candidate(AccountStatus.ACCEPTED, 9, true), candidate(AccountStatus.ACCEPTED, 20, false))) {
            assertThrows(IllegalArgumentException.class, () ->
                    transport.assignReplacement(handover, owner, invalid, true));
        }
        assertNull(currentHandover().getReplacementVolunteerId());
        transport.assignReplacement(handover, owner, selected, true);
        assertEquals(selected, currentHandover().getReplacementVolunteerId());
        assertEquals(outgoing, currentTrip().getVolunteerId());
        assertEquals(DonationStatus.ON_HOLD, currentTrip().getStatus());
        assertThrows(IllegalArgumentException.class, () -> transport.getHandoverInfo(handover, outsider));
        var info = transport.getHandoverInfo(handover, selected);
        assertEquals("0500000000", info.outgoingPhone());
        assertEquals("Roadside", info.pickup().getLabel());
        assertEquals(10, info.weightKg());
        assertTrue(info.remaining().isPositive());
    }

    @Test
    void openOfferRechecksAvailabilityAtAcceptance() {
        UUID selected = prepareHandover();
        UUID unsuitable = candidate(AccountStatus.ACCEPTED, 20, false);
        assertThrows(IllegalStateException.class, () -> transport.acceptReplacement(handover, selected));
        assertThrows(IllegalArgumentException.class, () -> transport.offerReplacement(handover, outgoing, true));
        assertEquals(List.of(selected), transport.offerReplacement(handover, owner, true));
        assertThrows(IllegalArgumentException.class, () -> transport.acceptReplacement(handover, unsuitable));
        Donation busy = createTestDonation(DonationStatus.RESERVED, LocalDateTime.now());
        database.execute(em -> {
            em.find(Donation.class, busy.getId()).setVolunteerId(selected);
            return null;
        });
        assertThrows(IllegalArgumentException.class, () -> transport.acceptReplacement(handover, selected));
        assertNull(currentHandover().getReplacementAssignedAt());
    }

    private boolean tryAccept(CountDownLatch ready, CountDownLatch start, UUID task, UUID volunteer, String rejection) {
        ready.countDown();
        await(start);
        try {
            transport.acceptReplacement(task, volunteer);
            return true;
        } catch (IllegalArgumentException | IllegalStateException rejected) {
            assertEquals(rejection, rejected.getMessage());
            return false;
        }
    }

    private void race(UUID firstTask, UUID first, UUID secondTask, UUID second) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            CountDownLatch ready = new CountDownLatch(2);
            String rejection = firstTask.equals(secondTask) ? "Already assigned." : "Ineligible replacement.";
            var a = pool.submit(() -> tryAccept(ready, start, firstTask, first, rejection));
            var b = pool.submit(() -> tryAccept(ready, start, secondTask, second, rejection));
            await(ready);
            start.countDown();
            assertNotEquals(a.get(), b.get());
        }
    }

    @Test
    void onlyOneVolunteerCanAccept() throws Exception {
        UUID first = prepareHandover();
        UUID second = candidate(AccountStatus.ACCEPTED, 15, false);
        transport.offerReplacement(handover, owner, false);
        race(handover, first, handover, second);
        UUID winner = currentHandover().getReplacementVolunteerId();
        assertTrue(List.of(first, second).contains(winner));
        assertThrows(IllegalStateException.class, () -> transport.acceptReplacement(handover, winner));
        assertEquals(outgoing, currentTrip().getVolunteerId());
    }

    @Test
    void oneVolunteerCannotReserveTwoHandovers() throws Exception {
        UUID selected = prepareHandover();
        transport.offerReplacement(handover, owner, false);
        UUID firstTask = handover;
        UUID firstOwner = owner;
        interruptTrip();
        database.execute(em -> {
            em.find(Donation.class, trip.getId()).setOrganizationId(firstOwner);
            return null;
        });
        UUID secondTask = currentTrip().getTransportAttemptId();
        transport.offerReplacement(secondTask, firstOwner, false);
        race(firstTask, selected, secondTask, selected);
        assertEquals(1, database.readAll(TransportHandover.class).stream()
                .filter(h -> selected.equals(h.getReplacementVolunteerId())).count());
    }

    @Test
    void independentConfirmationsTransferOnlyOnceAndPreserveHistory() {
        UUID selected = prepareHandover();
        transport.assignReplacement(handover, owner, selected, true);
        assertThrows(IllegalArgumentException.class, () -> transport.confirmHandover(handover, owner));
        assertEquals(DonationStatus.ON_HOLD, transport.confirmHandover(handover, selected));
        var first = currentHandover().getReplacementConfirmedAt();
        assertNotNull(first);
        assertEquals(DonationStatus.ON_HOLD, transport.confirmHandover(handover, selected));
        assertEquals(first, currentHandover().getReplacementConfirmedAt());
        assertNull(currentHandover().getOutgoingConfirmedAt());
        assertEquals(outgoing, currentTrip().getVolunteerId());
        assertEquals(DonationStatus.IN_TRANSIT, transport.confirmHandover(handover, outgoing));
        assertEquals(selected, currentTrip().getVolunteerId());
        assertEquals(trip.getOriginalPickupAt(), currentTrip().getOriginalPickupAt());
        assertEquals(trip.getMaxDeliveryDuration(), currentTrip().getMaxDeliveryDuration());
        transport.reportTransportationIncident(trip.getId(), selected, "Second breakdown",
                new Location(33, 35, null, "Station"), handover);
        UUID next = currentTrip().getTransportAttemptId();
        assertThrows(IllegalStateException.class, () -> transport.confirmHandover(handover, outgoing));
        UUID third = candidate(AccountStatus.ACCEPTED, 15, true);
        transport.assignReplacement(next, owner, third, true);
        transport.confirmHandover(next, selected);
        transport.confirmHandover(next, third);
        assertEquals(third, currentTrip().getVolunteerId());
        assertEquals(2, database.readAll(Incident.class).size());
        assertEquals(2, database.readAll(TransportHandover.class).size());
        assertTrue(currentHandover().isFullyConfirmed());
        assertEquals("Roadside", currentHandover().getFoodLocation().getLabel());
    }

    @Test
    void lateSecondConfirmationCommitsIncompleteWithoutTransfer() {
        UUID selected = prepareHandover();
        transport.assignReplacement(handover, owner, selected, true);
        transport.confirmHandover(handover, outgoing);
        database.execute(em -> {
            em.find(Donation.class, trip.getId()).setOriginalPickupAt(LocalDateTime.now().minusHours(3));
            return null;
        });
        assertEquals(DonationStatus.INCOMPLETE, transport.confirmHandover(handover, selected));
        assertEquals(DonationStatus.INCOMPLETE, currentTrip().getStatus());
        assertEquals(outgoing, currentTrip().getVolunteerId());
        assertNull(currentHandover().getReplacementConfirmedAt());
    }

    @Test
    void expiryPreventsTransferEvenBeforeLifecycleUpdatesStatus() {
        UUID selected = prepareHandover();
        transport.assignReplacement(handover, owner, selected, false);
        transport.confirmHandover(handover, outgoing);
        database.execute(em -> {
            em.find(Donation.class, trip.getId()).setExpiresAt(LocalDateTime.now().minusMinutes(1));
            return null;
        });
        assertEquals(DonationStatus.INCOMPLETE, transport.confirmHandover(handover, selected));
        assertEquals(DonationStatus.INCOMPLETE, currentTrip().getStatus());
        assertEquals(outgoing, currentTrip().getVolunteerId());
        assertNull(currentHandover().getReplacementConfirmedAt());
    }

    @Test
    void overdueLocationReportCommitsIncompleteWithoutCreatingHandover() {
        startTrip();
        database.execute(em -> {
            em.find(Donation.class, trip.getId()).setOriginalPickupAt(LocalDateTime.now().minusHours(3));
            return null;
        });
        assertThrows(IllegalStateException.class, () ->
                transport.reportTransportationIncident(trip.getId(), outgoing, "stop", roadside, null));
        assertEquals(DonationStatus.INCOMPLETE, currentTrip().getStatus());
        assertTrue(database.readAll(TransportHandover.class).isEmpty());
    }

    @Test
    void cannotResumeBlockedOrClosedTrip() {
        UUID selected = prepareHandover();
        transport.assignReplacement(handover, owner, selected, false);
        transport.confirmHandover(handover, outgoing);
        for (DonationStatus status : List.of(DonationStatus.BLOCKED, DonationStatus.CANCELLED,
                DonationStatus.EXPIRED, DonationStatus.PERMANENTLY_CLOSED, DonationStatus.INCOMPLETE)) {
            database.execute(em -> {
                em.find(Donation.class, trip.getId()).setStatus(status);
                return null;
            });
            assertThrows(IllegalStateException.class, () -> transport.confirmHandover(handover, selected));
            assertEquals(status, currentTrip().getStatus());
            assertNull(currentHandover().getReplacementConfirmedAt());
        }
    }

    private FoodSafetyService safety;
    private UUID admin;
    private UUID reportId;

    private void reportConcern(Donation donation) {
        trip = donation;
        safety = new FoodSafetyService(database);
        admin = database.execute(em -> {
            LocalDateTime now = LocalDateTime.now();
            Admin a = new Admin(UUID.randomUUID(), UUID.randomUUID() + "@test.com", "private",
                    "Reviewer", now, now, null, null, AccountStatus.ACCEPTED);
            em.persist(a);
            return a.getId();
        });
        reportId = safety.reportFoodSafetyIncident(trip.getId(), trip.getVolunteerId(),
                "Packaging", "Broken seal").getId();
    }

    private long blockId;

    private void blockTrip() {
        blockId = safety.blockDonation(reportId, admin, "Inspect packaging").getId();
    }

    @Test
    void reportsAndReviewsPreserveOriginalEvidence() {
        reportConcern(createTestDonation(DonationStatus.RESERVED, null));
        Incident second = safety.reportFoodSafetyIncident(trip.getId(), trip.getOrganizationId(),
                "Temperature", "Warm on arrival");
        assertEquals(trip.getOrganizationId(), second.getReporterId());
        assertNotEquals(reportId, second.getId());
        assertEquals(2, safety.getIncidents(admin).size());
        safety.reviewIncident(reportId, admin, "Check with driver");
        safety.resolveIncident(reportId, admin, "Inspected");
        var details = safety.getIncident(reportId, admin);
        assertEquals(DonationStatus.RESERVED, details.status());
        assertEquals(trip.getId(), details.report().getDonationId());
        assertEquals(trip.getVolunteerId(), details.report().getReporterId());
        assertEquals("Packaging", details.report().getProblemType());
        assertEquals("Broken seal", details.report().getDescription());
        assertNotNull(details.report().getReportedAt());
        var history = safety.getDecisionHistory(trip.getId(), admin);
        assertEquals(List.of(Action.REVIEW, Action.RESOLVE),
                history.stream().map(AdministrativeDecision::getAction).toList());
        assertEquals("Check with driver", history.getFirst().getReason());
        assertEquals(admin, history.getFirst().getAdministratorId());
        assertEquals(reportId, history.getFirst().getIncidentId());
        assertNotNull(history.getFirst().getDecidedAt());
    }

    @Test
    void rejectsInvalidSafetyReportsAndUnrelatedAccounts() {
        reportConcern(createTestDonation(DonationStatus.AVAILABLE, null));
        UUID id = trip.getId();
        UUID volunteer = trip.getVolunteerId();
        Donation unrelated = createTestDonation(DonationStatus.RESERVED, null);
        for (UUID actor : List.of(UUID.randomUUID(), admin, unrelated.getOrganizationId(),
                unrelated.getVolunteerId(), trip.getRestaurantId())) {
            assertThrows(SecurityException.class, () -> safety.reportFoodSafetyIncident(id, actor, "a", "b"));
        }
        assertThrows(SecurityException.class, () -> safety.reportFoodSafetyIncident(id, null, "a", "b"));
        assertThrows(IllegalArgumentException.class, () ->
                safety.reportFoodSafetyIncident(UUID.randomUUID(), volunteer, "a", "b"));
        assertThrows(IllegalArgumentException.class, () -> safety.reportFoodSafetyIncident(null, volunteer, "a", "b"));
        assertThrows(IllegalArgumentException.class, () -> safety.reportFoodSafetyIncident(id, volunteer, " ", "b"));
        assertThrows(IllegalArgumentException.class, () -> safety.reportFoodSafetyIncident(id, volunteer, "a", ""));
        database.execute(em -> {
            em.find(Volunteer.class, volunteer).setAccountStatus(AccountStatus.BLOCKED);
            return null;
        });
        assertThrows(SecurityException.class, () -> safety.reportFoodSafetyIncident(id, volunteer, "a", "b"));
        assertEquals(1, safety.getIncidents(admin).size());
    }

    @Test
    void administrativeActionsRequireAcceptedAdmin() {
        reportConcern(createTestDonation(DonationStatus.RESERVED, null));
        UUID actor = trip.getOrganizationId();
        assertThrows(SecurityException.class, () -> safety.getIncidents(actor));
        assertThrows(SecurityException.class, () -> safety.getIncident(reportId, actor));
        assertThrows(SecurityException.class, () -> safety.reviewIncident(reportId, actor, "notes"));
        assertThrows(SecurityException.class, () -> safety.getDecisionHistory(trip.getId(), actor));
        assertThrows(SecurityException.class, () -> safety.blockDonation(reportId, actor, "hold"));
        assertThrows(IllegalArgumentException.class, () -> safety.blockDonation(reportId, admin, " "));
        assertTrue(safety.getDecisionHistory(trip.getId(), admin).isEmpty());
        blockTrip();
        assertThrows(SecurityException.class, () -> safety.unblockDonation(trip.getId(), actor, blockId, "safe"));
        assertThrows(SecurityException.class, () -> safety.permanentlyCloseDonation(trip.getId(), actor, blockId, "unsafe"));
        database.execute(em -> {
            em.find(Admin.class, admin).setAccountStatus(AccountStatus.REJECTED);
            return null;
        });
        assertThrows(SecurityException.class, () -> safety.unblockDonation(trip.getId(), admin, blockId, "safe"));
        assertEquals(DonationStatus.BLOCKED, currentTrip().getStatus());
    }

    @Test
    void blockRequiresFoodSafetyEvidenceAndActiveState() {
        interruptTrip();
        UUID transportReport = database.readAll(Incident.class).getFirst().getId();
        reportConcern(trip);
        assertEquals(1, safety.getIncidents(admin).size());
        assertThrows(IllegalArgumentException.class, () -> safety.blockDonation(transportReport, admin, "hold"));
        for (DonationStatus status : List.of(DonationStatus.EXPIRED, DonationStatus.INCOMPLETE,
                DonationStatus.CANCELLED, DonationStatus.DELIVERED, DonationStatus.PERMANENTLY_CLOSED)) {
            database.execute(em -> {
                em.find(Donation.class, trip.getId()).setStatus(status);
                return null;
            });
            assertThrows(IllegalStateException.class, this::blockTrip);
            assertEquals(status, currentTrip().getStatus());
        }
        assertTrue(safety.getDecisionHistory(trip.getId(), admin).isEmpty());
    }

    @Test
    void suspendedTripRejectsBlockButResumedTransportAllowsIt() {
        UUID selected = prepareHandover();
        transport.assignReplacement(handover, owner, selected, false);
        transport.confirmHandover(handover, outgoing);
        var confirmed = currentHandover().getOutgoingConfirmedAt();
        reportConcern(trip);
        assertThrows(IllegalStateException.class, this::blockTrip);
        assertThrows(IllegalStateException.class, () -> safety.blockByDonation(trip.getId(), admin, "Hold"));
        assertTrue(safety.getDecisionHistory(trip.getId(), admin).isEmpty());
        assertEquals(DonationStatus.ON_HOLD, currentTrip().getStatus());
        assertEquals(confirmed, currentHandover().getOutgoingConfirmedAt());
        assertEquals(trip.getOriginalPickupAt(), currentTrip().getOriginalPickupAt());
        assertEquals(outgoing, currentTrip().getVolunteerId());
        assertEquals(DonationStatus.IN_TRANSIT, transport.confirmHandover(handover, selected));
        blockTrip();
        assertThrows(IllegalStateException.class, this::blockTrip);
        assertThrows(IllegalStateException.class, () -> transport.reportTransportationIncident(trip.getId(), selected, "blocked", roadside, handover));
        assertThrows(IllegalStateException.class, () -> transport.confirmHandover(handover, selected));
        safety.unblockDonation(trip.getId(), admin, blockId, "Rechecked");
        assertEquals(DonationStatus.IN_TRANSIT, currentTrip().getStatus());
        assertEquals(selected, currentTrip().getVolunteerId());
        var history = safety.getDecisionHistory(trip.getId(), admin);
        assertEquals(2, history.size());
        assertEquals(DonationStatus.IN_TRANSIT, history.getFirst().getPreviousStatus());
        assertEquals(DonationStatus.BLOCKED, history.getFirst().getResultingStatus());
        assertEquals("Inspect packaging", history.getFirst().getReason());
        assertEquals(Action.UNBLOCK, history.getLast().getAction());
    }

    @Test
    void unblockingDistinguishesMissedPickupFromFailedDelivery() {
        for (boolean foodExpiry : List.of(true, false)) {
            reportConcern(createTestDonation(DonationStatus.RESERVED, null));
            blockTrip();
            database.execute(em -> {
                Donation d = em.find(Donation.class, trip.getId());
                if (foodExpiry) {
                    d.setExpiresAt(LocalDateTime.now().minusMinutes(1));
                } else {
                    d.setLatestPickupAt(LocalDateTime.now().minusMinutes(1));
                }
                return null;
            });
            safety.unblockDonation(trip.getId(), admin, blockId, "Safe");
            assertEquals(DonationStatus.EXPIRED, currentTrip().getStatus());
        }
        reportConcern(createTestDonation(DonationStatus.IN_TRANSIT, LocalDateTime.now().minusHours(3).withNano(0)));
        blockTrip();
        safety.unblockDonation(trip.getId(), admin, blockId, "Safe");
        assertEquals(DonationStatus.INCOMPLETE, currentTrip().getStatus());
        assertEquals(trip.getOriginalPickupAt(), currentTrip().getOriginalPickupAt());
        assertEquals(trip.getMaxDeliveryDuration(), currentTrip().getMaxDeliveryDuration());
    }

    @Test
    void pendingConfirmationHistorySurvivesReview() {
        LocalDateTime now = LocalDateTime.now().withNano(0);
        reportConcern(createTestDonation(DonationStatus.AWAITING_CONFIRMATION, now.minusHours(1)));
        database.execute(em -> {
            Donation d = em.find(Donation.class, trip.getId());
            d.setAwaitingConfirmationSince(now.minusMinutes(5));
            d.setTransporterConfirmedAt(now.minusMinutes(4));
            return null;
        });
        blockTrip();
        safety.unblockDonation(trip.getId(), admin, blockId, "Safe");
        assertEquals(DonationStatus.AWAITING_CONFIRMATION, currentTrip().getStatus());
        assertEquals(now.minusMinutes(4), currentTrip().getTransporterConfirmedAt());
        assertEquals(now.minusMinutes(5), currentTrip().getAwaitingConfirmationSince());
        assertNull(currentTrip().getOrganizationConfirmedAt());
    }

    @Test
    void closureReleasesReservationWithoutErasingIt() {
        UUID selected = prepareHandover();
        transport.assignReplacement(handover, owner, selected, true);
        transport.confirmHandover(handover, outgoing);
        transport.confirmHandover(handover, selected);
        reportConcern(currentTrip());
        blockTrip();
        UUID blocked = trip.getId();
        UUID originalTask = handover;
        UUID organization = owner;
        interruptTrip();
        database.execute(em -> {
            em.find(Donation.class, trip.getId()).setOrganizationId(organization);
            return null;
        });
        UUID next = currentTrip().getTransportAttemptId();
        assertThrows(IllegalArgumentException.class, () -> transport.assignReplacement(next, organization, selected, true));
        assertThrows(IllegalArgumentException.class, () -> safety.permanentlyCloseDonation(blocked, admin, blockId, " "));
        safety.permanentlyCloseDonation(blocked, admin, blockId, "Unsafe");
        assertThrows(IllegalStateException.class, () -> safety.unblockDonation(blocked, admin, blockId, "Safe"));
        assertThrows(IllegalStateException.class, () -> transport.confirmHandover(originalTask, selected));
        assertThrows(IllegalStateException.class, () -> transport.assignReplacement(originalTask, organization, selected, true));
        assertEquals(DonationStatus.PERMANENTLY_CLOSED, database.read(Donation.class, blocked).getStatus());
        assertEquals(selected, database.read(TransportHandover.class, originalTask).getReplacementVolunteerId());
        assertEquals(Action.PERMANENTLY_CLOSE, safety.getDecisionHistory(blocked, admin).getLast().getAction());
        transport.assignReplacement(next, organization, selected, true);
    }

    @Test
    void missingConfirmationFailsEvenInsideReminderWindow() {
        LocalDateTime now = LocalDateTime.now().withNano(0);
        reportConcern(createTestDonation(DonationStatus.AWAITING_CONFIRMATION, now.minusHours(2).minusMinutes(1)));
        database.execute(em -> {
            Donation d = em.find(Donation.class, trip.getId());
            d.setAwaitingConfirmationSince(now.minusMinutes(5));
            d.setOrganizationConfirmedAt(now.minusMinutes(2));
            return null;
        });
        blockTrip();
        safety.unblockDonation(trip.getId(), admin, blockId, "Checked");
        assertEquals(DonationStatus.INCOMPLETE, currentTrip().getStatus());
        assertEquals(now.minusMinutes(2), currentTrip().getOrganizationConfirmedAt());
        assertEquals(DonationStatus.INCOMPLETE, safety.getDecisionHistory(trip.getId(), admin)
                .getLast().getResultingStatus());
    }

    @Test
    void bothConfirmationsMustArriveByOriginalDeadline() {
        LocalDateTime now = LocalDateTime.now().withNano(0);
        for (int offset : List.of(-1, 0, 1)) {
            reportConcern(createTestDonation(DonationStatus.AWAITING_CONFIRMATION, now.minusHours(3)));
            database.execute(em -> {
                Donation d = em.find(Donation.class, trip.getId());
                d.setAwaitingConfirmationSince(now.minusMinutes(65));
                if (offset >= 0) {
                    d.setTransporterConfirmedAt(now.minusMinutes(62));
                    d.setOrganizationConfirmedAt(now.minusHours(1).plusSeconds(offset));
                }
                return null;
            });
            blockTrip();
            safety.unblockDonation(trip.getId(), admin, blockId, "Checked");
            assertEquals(offset == 0 ? DonationStatus.DELIVERED : DonationStatus.INCOMPLETE,
                    currentTrip().getStatus());
        }
    }

    @Test
    void onlyOneConcurrentAdministrativeOutcomeCommits() throws Exception {
        reportConcern(createTestDonation(DonationStatus.RESERVED, null));
        blockTrip();
        CountDownLatch start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var unblock = pool.submit(() -> {
                await(start);
                try {
                    return safety.unblockDonation(trip.getId(), admin, blockId, "Safe");
                } catch (IllegalStateException alreadyManaged) {
                    return null;
                }
            });
            var close = pool.submit(() -> {
                await(start);
                try {
                    return safety.permanentlyCloseDonation(trip.getId(), admin, blockId, "Unsafe");
                } catch (IllegalStateException alreadyManaged) {
                    return null;
                }
            });
            start.countDown();
            var restored = unblock.get();
            var closed = close.get();
            assertNotEquals(restored == null, closed == null);
            var history = safety.getDecisionHistory(trip.getId(), admin);
            assertEquals(2, history.size());
            assertEquals((restored == null ? closed : restored).getId(), history.getLast().getId());
            assertEquals(restored == null ? DonationStatus.PERMANENTLY_CLOSED : DonationStatus.RESERVED,
                    currentTrip().getStatus());
            assertEquals(currentTrip().getStatus(), history.getLast().getResultingStatus());
        }
    }

    @Test
    void blockAndFinalConfirmationSerializeOnDonation() throws Exception {
        UUID selected = prepareHandover();
        transport.assignReplacement(handover, owner, selected, true);
        transport.confirmHandover(handover, outgoing);
        reportConcern(trip);
        CountDownLatch start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var block = pool.submit(() -> {
                await(start);
                try {
                    blockTrip();
                    return true;
                } catch (IllegalStateException stopped) {
                    assertEquals("Only active donations can be blocked.", stopped.getMessage());
                    return false;
                }
            });
            var confirm = pool.submit(() -> {
                await(start);
                return transport.confirmHandover(handover, selected);
            });
            start.countDown();
            boolean blocked = block.get();
            assertEquals(DonationStatus.IN_TRANSIT, confirm.get());
            assertEquals(blocked ? DonationStatus.BLOCKED : DonationStatus.IN_TRANSIT, currentTrip().getStatus());
            assertTrue(currentHandover().isFullyConfirmed());
            assertEquals(selected, currentTrip().getVolunteerId());
            var history = safety.getDecisionHistory(trip.getId(), admin);
            assertEquals(blocked ? 1 : 0, history.size());
            if (blocked) assertEquals(DonationStatus.IN_TRANSIT, history.getFirst().getPreviousStatus());
        }
    }

    @Test
    void delayLeavesDriverAndDeadlineIntactAndCannotCreateHandover() {
        trip = createTestDonation(DonationStatus.IN_TRANSIT, LocalDateTime.now().withNano(0));
        transport = new TransportationIncidentService(database);
        UUID driver = trip.getVolunteerId();
        assertThrows(IllegalArgumentException.class, () -> transport.reportDelay(trip.getId(), driver, " "));
        assertThrows(IllegalArgumentException.class, () -> transport.reportDelay(trip.getId(), trip.getOrganizationId(), "No"));
        Incident delay = transport.reportDelay(trip.getId(), driver, "Construction");
        assertEquals(IncidentType.TRANSPORTATION_DELAY, database.read(Incident.class, delay.getId()).getType());
        assertEquals(DonationStatus.IN_TRANSIT, currentTrip().getStatus());
        assertEquals(driver, currentTrip().getVolunteerId());
        assertEquals(trip.getOriginalPickupAt(), currentTrip().getOriginalPickupAt());
        assertTrue(database.readAll(TransportHandover.class).isEmpty());
        Incident stop = transport.reportTransportationIncident(trip.getId(), driver, "Engine stopped", roadside, null);
        assertEquals(stop.getId(), database.read(TransportHandover.class, currentTrip().getTransportAttemptId()).getIncidentId());
        assertEquals(2, transport.transportationIncidents(trip.getId(), trip.getOrganizationId()).size());
    }

    @Test
    void independentVolunteerCanInspectAndAcceptOnlyOpenWork() {
        interruptTrip();
        assertTrue(transport.offerReplacement(handover, owner, true).isEmpty());
        assertNull(currentHandover().getOfferedAt());
        UUID independent = database.execute(em -> {
            Volunteer v = new Volunteer(UUID.randomUUID(), UUID.randomUUID() + "@test.com", "private",
                    "Independent", LocalDateTime.now(), LocalDateTime.now(), "123", null,
                    AccountStatus.ACCEPTED, null, new Vehicle(null, "Van", 20, true, UUID.randomUUID().toString()));
            em.persist(v);
            em.find(Donation.class, trip.getId()).setDropoffLocation(new Location(32, 35, null, "Depot"));
            return v.getId();
        });
        assertTrue(transport.suitableReplacements(handover, owner, true).isEmpty());
        assertThrows(IllegalArgumentException.class, () -> transport.assignReplacement(handover, owner, independent, true));
        assertEquals(List.of(independent), transport.offerReplacement(handover, owner, true));
        var offer = transport.availableOffers(independent).getFirst();
        assertEquals("Roadside", offer.pickup().getLabel());
        assertEquals("Depot", offer.dropoff().getLabel());
        assertEquals("Rice", offer.food().getFirst().name());
        assertEquals(2, offer.food().getFirst().quantity());
        assertEquals(trip.getOriginalPickupAt().plus(trip.getMaxDeliveryDuration()), offer.deadline());
        assertTrue(transport.pendingPickups(independent).isEmpty());
        assertThrows(IllegalArgumentException.class, () -> transport.getHandoverInfo(handover, independent));
        transport.acceptReplacement(handover, independent);
        assertEquals(handover, transport.pendingPickups(independent).getFirst().handoverId());
        assertTrue(transport.pendingPickups(outgoing).isEmpty());
        assertTrue(transport.availableOffers(independent).isEmpty());
        assertEquals(outgoing, currentTrip().getVolunteerId());
    }

    @Test
    void pendingPickupRefreshReleasesExpiredReservationWithoutLosingHistory() {
        UUID selected = prepareHandover();
        transport.assignReplacement(handover, owner, selected, false);
        transport.confirmHandover(handover, outgoing);
        database.execute(em -> {
            em.find(Donation.class, trip.getId()).setExpiresAt(LocalDateTime.now().minusSeconds(5));
            return null;
        });
        assertTrue(transport.pendingPickups(selected).isEmpty());
        assertEquals(DonationStatus.INCOMPLETE, currentTrip().getStatus());
        assertEquals(selected, currentHandover().getReplacementVolunteerId());
        assertNotNull(currentHandover().getOutgoingConfirmedAt());
        assertNull(currentHandover().getReplacementConfirmedAt());
    }

    @Test
    void prePickupInterruptionSupportsDirectAndOpenReassignmentWithoutTransfer() {
        for (boolean open : List.of(false, true)) {
            startTrip();
            UUID selected = candidate(AccountStatus.ACCEPTED, 20, true);
            database.execute(em -> {
                Donation d = em.find(Donation.class, trip.getId());
                d.setStatus(DonationStatus.RESERVED);
                d.setOriginalPickupAt(null);
                return null;
            });
            transport.reportTransportationIncident(trip.getId(), outgoing, "Cannot collect", null, null);
            handover = currentTrip().getTransportAttemptId();
            assertEquals(DonationStatus.RESERVED, currentTrip().getStatus());
            assertNull(currentTrip().getVolunteerId());
            assertEquals(owner, currentTrip().getOrganizationId());
            assertEquals("Restaurant", currentHandover().getFoodLocation().getLabel());
            if (open) {
                transport.offerReplacement(handover, owner, true);
                assertEquals(currentTrip().getLatestPickupAt(), transport.availableOffers(selected).getFirst().deadline());
                transport.acceptReplacement(handover, selected);
            } else {
                transport.assignReplacement(handover, owner, selected, true);
            }
            assertEquals(selected, currentTrip().getVolunteerId());
            assertEquals(DonationStatus.RESERVED, currentTrip().getStatus());
            assertNull(currentTrip().getOriginalPickupAt());
            assertTrue(transport.pendingPickups(selected).isEmpty());
            assertThrows(IllegalStateException.class, () -> transport.confirmHandover(handover, selected));
            assertThrows(IllegalStateException.class, () -> transport.withdrawReplacement(handover, owner));
        }
    }

    @Test
    void cancellingReservationInvalidatesOldOfferAndPreservesHistory() {
        startTrip();
        UUID selected = candidate(AccountStatus.ACCEPTED, 20, true);
        database.execute(em -> {
            Donation d = em.find(Donation.class, trip.getId());
            d.setOriginalPickupAt(null);
            d.setStatus(DonationStatus.RESERVED);
            return null;
        });
        transport.reportTransportationIncident(trip.getId(), outgoing, "Cannot collect", null, null);
        UUID oldAttempt = currentTrip().getTransportAttemptId();
        transport.offerReplacement(oldAttempt, owner, true);
        assertEquals(oldAttempt, transport.availableOffers(selected).getFirst().handoverId());

        database.execute(em -> {
            Donation d = em.find(Donation.class, trip.getId(), LockModeType.PESSIMISTIC_WRITE);
            d.setOrganizationId(null);
            d.setStatus(DonationStatus.AVAILABLE);
            return null;
        });
        assertNull(currentTrip().getTransportAttemptId());
        database.execute(em -> {
            Donation d = em.find(Donation.class, trip.getId(), LockModeType.PESSIMISTIC_WRITE);
            d.setOrganizationId(owner);
            d.setStatus(DonationStatus.PENDING_ASSIGNMENT);
            d.setStatus(DonationStatus.RESERVED);
            return null;
        });

        assertTrue(transport.availableOffers(selected).isEmpty());
        assertThrows(IllegalStateException.class, () -> transport.acceptReplacement(oldAttempt, selected));
        assertThrows(IllegalStateException.class, () -> transport.assignReplacement(oldAttempt, owner, selected, true));
        var history = transport.transportationIncidents(trip.getId(), owner);
        assertEquals(oldAttempt, history.getFirst().handover().getId());
        assertNull(history.getFirst().currentAttemptId());

        database.execute(em -> {
            em.find(Donation.class, trip.getId(), LockModeType.PESSIMISTIC_WRITE).setVolunteerId(outgoing);
            return null;
        });
        transport.reportTransportationIncident(trip.getId(), outgoing, "Cannot collect again", null, null);
        UUID newAttempt = currentTrip().getTransportAttemptId();
        assertNotEquals(oldAttempt, newAttempt);
        transport.offerReplacement(newAttempt, owner, true);
        assertEquals(List.of(newAttempt), transport.availableOffers(selected).stream()
                .map(TransportationIncidentService.AvailableOffer::handoverId).toList());
        transport.acceptReplacement(newAttempt, selected);
        assertEquals(selected, currentTrip().getVolunteerId());
    }

    @Test
    void revokedAfterFirstConfirmationCannotReceiveCustody() {
        UUID selected = prepareHandover();
        transport.assignReplacement(handover, owner, selected, true);
        transport.confirmHandover(handover, selected);
        database.execute(em -> {
            em.find(Volunteer.class, selected).setAccountStatus(AccountStatus.BLOCKED);
            return null;
        });
        assertThrows(IllegalStateException.class, () -> transport.confirmHandover(handover, outgoing));
        assertNull(currentHandover().getOutgoingConfirmedAt());
        assertEquals(outgoing, currentTrip().getVolunteerId());
        assertEquals(DonationStatus.ON_HOLD, currentTrip().getStatus());
        assertNotNull(transport.withdrawReplacement(handover, owner));
    }

    @Test
    void withdrawalPreservesEvidenceAndRequiresTwoFreshConfirmations() {
        UUID first = prepareHandover();
        UUID second = candidate(AccountStatus.ACCEPTED, 20, true);
        transport.assignReplacement(handover, owner, first, true);
        transport.confirmHandover(handover, outgoing);
        assertThrows(IllegalArgumentException.class, () -> transport.withdrawReplacement(handover, first));
        UUID next = transport.withdrawReplacement(handover, owner).getId();
        assertNotEquals(handover, next);
        assertEquals(owner, currentHandover().getWithdrawnBy());
        assertNotNull(currentHandover().getOutgoingConfirmedAt());
        assertTrue(transport.pendingPickups(first).isEmpty());
        assertThrows(IllegalStateException.class, () -> transport.confirmHandover(handover, first));
        assertThrows(IllegalStateException.class, () -> transport.withdrawReplacement(handover, owner));
        assertThrows(IllegalArgumentException.class, () -> transport.offerReplacement(next, owner, false));
        transport.assignReplacement(next, owner, second, true);
        assertEquals(DonationStatus.ON_HOLD, transport.confirmHandover(next, second));
        assertEquals(DonationStatus.IN_TRANSIT, transport.confirmHandover(next, outgoing));
        assertEquals(second, currentTrip().getVolunteerId());
        assertEquals(trip.getOriginalPickupAt(), currentTrip().getOriginalPickupAt());
        assertThrows(IllegalStateException.class, () -> transport.withdrawReplacement(next, owner));
        reportConcern(currentTrip());
        var history = safety.inspectDonation(trip.getId(), admin).transportation();
        assertEquals(2, history.size());
        assertTrue(history.stream().anyMatch(r -> r.handover().getWithdrawnAt() != null
                && first.equals(r.handover().getReplacementVolunteerId())));
        assertTrue(history.stream().anyMatch(r -> r.handover().isFullyConfirmed()));
        assertThrows(SecurityException.class, () ->
                safety.reportFoodSafetyIncident(trip.getId(), first, "Seal", "Never received"));
    }

    @Test
    void pastCarrierCanReportSafetyButCannotReadCurrentTransferOrReplayLocation() {
        UUID selected = prepareHandover();
        transport.assignReplacement(handover, owner, selected, true);
        transport.confirmHandover(handover, outgoing);
        transport.confirmHandover(handover, selected);
        safety = new FoodSafetyService(database);
        assertEquals(trip.getId(), safety.myDonations(outgoing).getFirst().id());
        assertEquals(outgoing, safety.reportFoodSafetyIncident(trip.getId(), outgoing, "Seal", "Torn").getReporterId());
        assertThrows(SecurityException.class, () -> transport.transportationIncidents(trip.getId(), outgoing));
        assertThrows(IllegalStateException.class, () -> transport.reportTransportationIncident(
                trip.getId(), selected, "Stale", roadside, null));
        assertEquals(DonationStatus.IN_TRANSIT, currentTrip().getStatus());
        assertEquals(1, database.readAll(TransportHandover.class).size());
    }

    @Test
    void expiryCapsOfferAndCountdownAndSearchCannotDowngradeEquipment() {
        UUID selected = prepareHandover();
        LocalDateTime expiry = LocalDateTime.now().plusMinutes(4).withNano(0);
        database.execute(em -> {
            em.find(Donation.class, trip.getId()).setExpiresAt(expiry);
            return null;
        });
        transport.offerReplacement(handover, owner, true);
        assertThrows(IllegalArgumentException.class, () -> transport.suitableReplacements(handover, owner, false));
        assertEquals(expiry, transport.availableOffers(selected).getFirst().deadline());
        transport.acceptReplacement(handover, selected);
        Duration remaining = transport.getHandoverInfo(handover, selected).remaining();
        assertTrue(remaining.isPositive() && remaining.compareTo(Duration.ofMinutes(4)) <= 0);
    }

    @Test
    void revokedReplacementCannotReadContactsOrConfirmWithStaleSession() {
        UUID selected = prepareHandover();
        transport.assignReplacement(handover, owner, selected, false);
        database.execute(em -> {
            em.find(Volunteer.class, selected).setAccountStatus(AccountStatus.BLOCKED);
            return null;
        });
        assertThrows(SecurityException.class, () -> transport.pendingPickups(selected));
        assertThrows(SecurityException.class, () -> transport.getHandoverInfo(handover, selected));
        assertThrows(SecurityException.class, () -> transport.confirmHandover(handover, selected));
        assertNull(currentHandover().getReplacementConfirmedAt());
    }

    @Test
    void directFallbackCannotDowngradeEquipmentOrResetDeadline() {
        UUID selected = prepareHandover();
        transport.offerReplacement(handover, owner, true);
        var original = currentHandover().getOfferedAt();
        assertThrows(IllegalArgumentException.class, () -> transport.assignReplacement(handover, owner, selected, false));
        assertNull(currentHandover().getOfferWithdrawnAt());
        assertEquals(1, transport.availableOffers(selected).size());
        transport.assignReplacement(handover, owner, selected, true);
        assertEquals(original, currentHandover().getOfferedAt());
        assertNotNull(currentHandover().getOfferWithdrawnAt());
        assertEquals(trip.getOriginalPickupAt(), currentTrip().getOriginalPickupAt());
        assertThrows(IllegalStateException.class, () -> transport.acceptReplacement(handover, selected));
    }

    @Test
    void directFallbackAndOpenAcceptanceHaveOnlyOneWinner() throws Exception {
        UUID first = prepareHandover();
        UUID second = candidate(AccountStatus.ACCEPTED, 15, true);
        transport.offerReplacement(handover, owner, true);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var open = pool.submit(() -> tryAccept(ready, start, handover, first, "Already assigned."));
            var direct = pool.submit(() -> {
                ready.countDown();
                await(start);
                try {
                    transport.assignReplacement(handover, owner, second, true);
                    return true;
                } catch (IllegalStateException rejected) {
                    assertEquals("Already assigned.", rejected.getMessage());
                    return false;
                }
            });
            await(ready);
            start.countDown();
            assertNotEquals(open.get(), direct.get());
            assertEquals(open.get() ? first : second, currentHandover().getReplacementVolunteerId());
            assertEquals(direct.get(), currentHandover().getOfferWithdrawnAt() != null);
        }
    }

    @Test
    void staleAdministrativeActionsCannotAffectANewerBlock() {
        reportConcern(createTestDonation(DonationStatus.RESERVED, null));
        UUID target = trip.getId();
        safety.reportFoodSafetyIncident(target, trip.getOrganizationId(), "Seal", "Loose");
        assertEquals(2, safety.inspectDonation(target, admin).reports().size());
        assertThrows(SecurityException.class, () -> safety.inspectDonation(target, trip.getVolunteerId()));
        blockTrip();
        long old = blockId;
        safety.unblockDonation(target, admin, old, "Checked");
        var current = safety.blockByDonation(target, admin, "New concern");
        assertThrows(IllegalStateException.class, () -> safety.unblockDonation(target, admin, old, "Stale"));
        assertThrows(IllegalStateException.class, () -> safety.permanentlyCloseDonation(target, admin, old, "Stale"));
        var snapshot = safety.inspectDonation(target, admin);
        assertEquals(current.getId(), snapshot.currentBlock().getId());
        assertEquals(DonationStatus.BLOCKED, snapshot.choice().status());
        assertEquals(3, snapshot.history().size());
        assertNull(current.getIncidentId());
        safety.permanentlyCloseDonation(target, admin, current.getId(), "Unsafe");
        assertEquals(DonationStatus.PERMANENTLY_CLOSED, currentTrip().getStatus());
    }

    @Test
    void unblockingReconcilesBothPendingAssignmentWindows() {
        for (var mode : com.foodrescue.common.enums.AssignmentMode.values()) {
            reportConcern(createTestDonation(DonationStatus.PENDING_ASSIGNMENT, null));
            var clock = java.time.Clock.fixed(java.time.Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS),
                    java.time.ZoneId.systemDefault());
            safety = new FoodSafetyService(database, clock);
            LocalDateTime now = LocalDateTime.now(clock);
            UUID token = UUID.randomUUID();
            database.execute(em -> {
                Donation d = em.find(Donation.class, trip.getId());
                d.setTransportAttemptId(token);
                d.setAssignmentMode(mode);
                d.setAssignmentRequestedAt(now.minusMinutes(8));
                return null;
            });
            blockTrip();
            safety.unblockDonation(trip.getId(), admin, blockId, "Checked");
            if (mode != com.foodrescue.common.enums.AssignmentMode.RESTAURANT_DELIVER) {
                assertEquals(DonationStatus.PENDING_ASSIGNMENT, currentTrip().getStatus());
                assertEquals(token, currentTrip().getTransportAttemptId());
                blockTrip();
                database.execute(em -> {
                    em.find(Donation.class, trip.getId()).setAssignmentRequestedAt(now.minusMinutes(9));
                    return null;
                });
                safety.unblockDonation(trip.getId(), admin, blockId, "Checked again");
            }
            assertEquals(DonationStatus.AVAILABLE, currentTrip().getStatus());
            assertNull(currentTrip().getTransportAttemptId());
            assertNull(currentTrip().getAssignmentRequestedAt());
            assertNull(currentTrip().getOrganizationId());
            assertNull(currentTrip().getVolunteerId());
        }
    }

    @Test
    void elapsedConfirmationWindowFailsBeforeMaximumDuration() {
        LocalDateTime now = LocalDateTime.now().withNano(0);
        reportConcern(createTestDonation(DonationStatus.AWAITING_CONFIRMATION, now.minusMinutes(30)));
        database.execute(em -> {
            Donation d = em.find(Donation.class, trip.getId());
            d.setAwaitingConfirmationSince(now.minusMinutes(15));
            d.setOrganizationConfirmedAt(now.minusMinutes(15));
            return null;
        });
        blockTrip();
        safety.unblockDonation(trip.getId(), admin, blockId, "Checked");
        assertEquals(DonationStatus.INCOMPLETE, currentTrip().getStatus());
        assertEquals(now.minusMinutes(15), currentTrip().getOrganizationConfirmedAt());
    }

    @Test
    void cancellationAndRebookingInvalidateOldOffersAndInterruptionTokens() throws Exception {
        startTrip();
        UUID replacement = candidate(AccountStatus.ACCEPTED, 12, true);
        database.execute(em -> {
            Donation d = em.find(Donation.class, trip.getId());
            d.setStatus(DonationStatus.AVAILABLE);
            d.setOrganizationId(null);
            d.setVolunteerId(null);
            d.setOriginalPickupAt(null);
            d.setPickupLocation(Location.addressOnly(null, "Restaurant reception"));
            d.setStorageRequirement(com.foodrescue.common.enums.StorageRequirement.REFRIGERATED);
            em.find(Volunteer.class, outgoing).setVehicle(vehicle());
            em.find(Volunteer.class, outgoing).getVehicle().setHasRefrigeration(true);
            return null;
        });
        Class.forName("ReservationScenario").getMethod("rebook", UUID.class, UUID.class, UUID.class, UUID.class)
                .invoke(null, trip.getId(), owner, outgoing, replacement);
    }

    @Test
    void pendingReplacementReservesVolunteerAcrossLifecycleUntilDeadline() throws Exception {
        UUID replacement = prepareHandover();
        transport.assignReplacement(handover, owner, replacement, true);
        Donation other = createTestDonation(DonationStatus.AVAILABLE, null);
        database.execute(em -> {
            Donation d = em.find(Donation.class, other.getId());
            d.setOrganizationId(null);
            d.setVolunteerId(null);
            d.addItem(new DonationItem(null, "Rice", false, false, null, null, 1, 5));
            return null;
        });
        Class.forName("ReservationScenario").getMethod("compete", UUID.class, UUID.class, UUID.class, UUID.class)
                .invoke(null, trip.getId(), other.getId(), owner, replacement);
    }

    @Test
    void expiredCollectionReleasesReservationAndPreservesAttemptHistory() {
        startTrip();
        UUID next = candidate(AccountStatus.ACCEPTED, 12, true);
        database.execute(em -> {
            Donation d = em.find(Donation.class, trip.getId());
            d.setStatus(DonationStatus.RESERVED);
            d.setOriginalPickupAt(null);
            return null;
        });
        transport.reportTransportationIncident(trip.getId(), outgoing, "Vehicle unavailable", null, null);
        UUID attempt = currentTrip().getTransportAttemptId();
        transport.offerReplacement(attempt, owner, true);
        database.execute(em -> {
            em.find(Donation.class, trip.getId()).setLatestPickupAt(LocalDateTime.now().minusSeconds(1));
            return null;
        });
        assertThrows(IllegalStateException.class, () -> transport.acceptReplacement(attempt, next));
        Donation expired = currentTrip();
        assertEquals(DonationStatus.EXPIRED, expired.getStatus());
        assertNull(expired.getOrganizationId());
        assertNull(expired.getTransportAttemptId());
        assertNotNull(database.read(TransportHandover.class, attempt));
    }

    @Test
    void refrigeratedVehiclesCannotAcceptFrozenOrDowngradedTasks() {
        UUID refrigerated = prepareHandover();
        UUID warm = candidate(AccountStatus.ACCEPTED, 12, false);
        database.execute(em -> {
            em.find(Donation.class, trip.getId()).setStorageRequirement(com.foodrescue.common.enums.StorageRequirement.FROZEN);
            return null;
        });
        assertTrue(transport.offerReplacement(handover, owner, false).isEmpty());
        assertThrows(IllegalArgumentException.class, () -> transport.assignReplacement(handover, owner, refrigerated, false));
        database.execute(em -> {
            em.find(Donation.class, trip.getId()).setStorageRequirement(com.foodrescue.common.enums.StorageRequirement.REFRIGERATED);
            return null;
        });
        assertThrows(IllegalArgumentException.class, () -> transport.assignReplacement(handover, owner, warm, false));
        assertEquals(List.of(refrigerated), transport.offerReplacement(handover, owner, false));
        assertTrue(currentHandover().getNeedsColdChain());
    }

    @Test
    void protectedIncidentRoutesOverOcsfWithRealTransactions() throws Exception {
        runIncidentScenario("IncidentSocketScenario");
        if (Boolean.getBoolean("incident.ui")) {
            clearTestData();
            runIncidentScenario("IncidentUiScenario");
        }
    }

    private void runIncidentScenario(String scenario) throws Exception {
        trip = createTestDonation(DonationStatus.IN_TRANSIT, LocalDateTime.now().withNano(0));
        owner = trip.getOrganizationId();
        UUID replacement = candidate(AccountStatus.ACCEPTED, 10, true);
        UUID reviewer = database.execute(em -> {
            em.find(Organization.class, owner).getVolunteers().add(em.find(Volunteer.class, trip.getVolunteerId()));
            em.find(Volunteer.class, trip.getVolunteerId()).setVehicle(
                    new Vehicle(null, "Van", 12, true, UUID.randomUUID().toString()));
            em.find(Donation.class, trip.getId()).addItem(
                    new DonationItem(null, "Rice", false, false, null, null, 2, 5));
            LocalDateTime now = LocalDateTime.now();
            Admin a = new Admin(UUID.randomUUID(), UUID.randomUUID() + "@test.com", "private",
                    "Reviewer", now, now, null, null, AccountStatus.ACCEPTED);
            em.persist(a);
            return a.getId();
        });
        // The OCSF server is in the unnamed package, inaccessible by import from this H2 fixture.
        Class.forName(scenario).getMethod("run", UUID.class, Volunteer.class,
                Organization.class, Volunteer.class, Admin.class).invoke(null, trip.getId(),
                database.read(Volunteer.class, trip.getVolunteerId()), database.read(Organization.class, owner),
                database.read(Volunteer.class, replacement), database.read(Admin.class, reviewer));
        assertEquals(DonationStatus.PERMANENTLY_CLOSED, currentTrip().getStatus());
        assertEquals(trip.getVolunteerId(), currentTrip().getVolunteerId());
    }

    private static Vehicle vehicle() {
        return new Vehicle(null, "Van", 200, false, UUID.randomUUID().toString());
    }

    private Donation createTestDonation(DonationStatus status,LocalDateTime pickupAt) {

        LocalDateTime now = LocalDateTime.now().withNano(0);

        return database.execute(em -> {

            Volunteer volunteer = new Volunteer(
                    UUID.randomUUID(),
                    UUID.randomUUID() + "@test.com",
                    "test-password",
                    "Test Volunteer",
                    now, now,
                    "0500000000",
                    null,
                    AccountStatus.ACCEPTED,
                    null, null
            );

            Restaurant restaurant = new Restaurant(
                    UUID.randomUUID(),
                    UUID.randomUUID() + "@test.com",
                    "test-password",
                    "Test Restaurant",
                    now, now,
                    "0500000001",
                    null,
                    AccountStatus.ACCEPTED,
                    null, null
            );

            Organization organization = new Organization(
                    UUID.randomUUID(),
                    UUID.randomUUID() + "@test.com",
                    "test-password",
                    "Test Organization",
                    now, now,
                    "0500000002",
                    null,
                    AccountStatus.ACCEPTED,
                    null, null, new OrganizationPreferences(new ArrayList<>(), new ArrayList<>(),
                            false, false, 10, new ArrayList<>()),
                    UUID.randomUUID().toString(),
                    new ArrayList<>()
            );

            em.persist(volunteer);
            em.persist(restaurant);
            em.persist(organization);

            Donation donation = new Donation(
                    UUID.randomUUID(),
                    restaurant.getId(),
                    organization.getId(),
                    volunteer.getId(),
                    List.of(),
                    status,
                    null,
                    null,
                    null,
                    now.plusHours(3),
                    now,
                    now,
                    now.minusHours(2),
                    now.plusHours(1),
                    Duration.ofHours(2),
                    pickupAt,
                    null,
                    null,
                    null,
                    null
            );

            em.persist(donation);

            return donation;
        });
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(15, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Concurrent test timed out");
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Concurrent test interrupted", exception);
        }
    }
}
