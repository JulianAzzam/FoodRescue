package com.foodrescue.server.persistence;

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
            entityManager.createQuery("delete from MenuItem").executeUpdate();
            entityManager.createQuery("delete from Menu").executeUpdate();
            entityManager.createQuery("delete from Vehicle").executeUpdate();
            entityManager.createQuery("delete from Storage").executeUpdate();
            return null;
        });
    }

    @Test
    void singletonInitializationCreatesOneFactoryAcrossThreads() {
        assertEquals(1, factoryCreations.get());
        initialInstances.forEach(adapter -> assertSame(database, adapter));
        assertSame(database, DatabaseAdapter.getInstance());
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

    private static Vehicle vehicle() {
        return new Vehicle(null, "Van", 200, false, UUID.randomUUID().toString());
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
