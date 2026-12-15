package com.foodrescue.server.persistence;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.EntityTransaction;
import org.junit.jupiter.api.Test;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class DatabaseAdapterFailureTest {
    @Test
    void commitsAndClosesBeforeReturningTheResult() throws Exception {
        try (Fixture fixture = new Fixture()) {
            assertEquals("result", fixture.adapter.execute(manager -> {
                fixture.events.add("operation");
                assertSame(fixture.manager, manager);
                return "result";
            }));
            assertEquals(List.of("factory.createEntityManager", "manager.getTransaction", "transaction.begin",
                    "operation", "transaction.commit", "manager.close"), fixture.events);
            assertFalse(fixture.active);
        }
    }

    @Test
    void rollbackAndCloseFailuresDoNotHideTheOperationFailure() throws Exception {
        try (Fixture fixture = new Fixture()) {
            RuntimeException original = new IllegalArgumentException("operation");
            RuntimeException rollback = new IllegalStateException("rollback");
            RuntimeException cleanup = new IllegalStateException("close");
            fixture.failures.put("transaction.rollback", rollback);
            fixture.failures.put("manager.close", cleanup);
            assertSame(original, assertThrows(IllegalArgumentException.class, () ->
                    fixture.adapter.execute(manager -> { throw original; })));
            assertArrayEquals(new Throwable[]{rollback, cleanup}, original.getSuppressed());
            assertTrue(fixture.events.contains("transaction.rollback"));
            assertTrue(fixture.events.contains("manager.close"));
        }
    }

    @Test
    void commitFailureTriggersRollbackAndClose() throws Exception {
        try (Fixture fixture = new Fixture()) {
            RuntimeException failure = new IllegalStateException("commit");
            fixture.failures.put("transaction.commit", failure);
            assertSame(failure, assertThrows(IllegalStateException.class, () ->
                    fixture.adapter.execute(manager -> null)));
            assertEquals(List.of("factory.createEntityManager", "manager.getTransaction", "transaction.begin",
                    "transaction.commit", "transaction.isActive", "transaction.rollback", "manager.close"),
                    fixture.events);
            assertFalse(fixture.active);
        }
    }

    @Test
    void transactionStatusFailureIsSuppressedAndManagerStillCloses() throws Exception {
        try (Fixture fixture = new Fixture()) {
            RuntimeException original = new IllegalStateException("operation");
            RuntimeException status = new IllegalStateException("transaction status");
            fixture.failures.put("transaction.isActive", status);
            assertSame(original, assertThrows(IllegalStateException.class, () ->
                    fixture.adapter.execute(manager -> { throw original; })));
            assertArrayEquals(new Throwable[]{status}, original.getSuppressed());
            assertEquals("manager.close", fixture.events.getLast());
        }
    }

    @Test
    void beginFailureRollsBackIfTheTransactionBecameActive() throws Exception {
        try (Fixture fixture = new Fixture()) {
            RuntimeException failure = new IllegalStateException("begin");
            fixture.failures.put("transaction.begin", failure);
            assertSame(failure, assertThrows(IllegalStateException.class, () ->
                    fixture.adapter.execute(manager -> fail("Callback must not run"))));
            assertTrue(fixture.events.contains("transaction.rollback"));
            assertEquals("manager.close", fixture.events.getLast());
        }
    }

    @Test
    void inactiveTransactionIsNotRolledBack() throws Exception {
        try (Fixture fixture = new Fixture()) {
            RuntimeException failure = new IllegalStateException("operation");
            assertSame(failure, assertThrows(IllegalStateException.class, () ->
                    fixture.adapter.execute(manager -> {
                        fixture.active = false;
                        throw failure;
                    })));
            assertFalse(fixture.events.contains("transaction.rollback"));
            assertEquals("manager.close", fixture.events.getLast());
        }
    }

    @Test
    void errorsAlsoTriggerRollbackAndCleanup() throws Exception {
        try (Fixture fixture = new Fixture()) {
            AssertionError failure = new AssertionError("operation");
            assertSame(failure, assertThrows(AssertionError.class, () ->
                    fixture.adapter.execute(manager -> { throw failure; })));
            assertTrue(fixture.events.contains("transaction.rollback"));
            assertEquals("manager.close", fixture.events.getLast());
        }
    }

    @Test
    void closesManagerWhenGettingTheTransactionFails() throws Exception {
        try (Fixture fixture = new Fixture()) {
            RuntimeException failure = new IllegalStateException("getTransaction");
            fixture.failures.put("manager.getTransaction", failure);
            assertSame(failure, assertThrows(IllegalStateException.class, () ->
                    fixture.adapter.execute(manager -> null)));
            assertEquals("manager.close", fixture.events.getLast());
        }
    }

    @Test
    void releasesTheLifecycleLockWhenManagerCreationFails() throws Exception {
        try (Fixture fixture = new Fixture()) {
            RuntimeException failure = new IllegalStateException("createEntityManager");
            fixture.failures.put("factory.createEntityManager", failure);
            assertSame(failure, assertThrows(IllegalStateException.class, () ->
                    fixture.adapter.execute(manager -> null)));
            fixture.failures.clear();
            assertEquals("recovered", fixture.adapter.execute(manager -> "recovered"));
        }
    }

    @Test
    void propagatesCloseFailureAfterSuccessfulCommit() throws Exception {
        try (Fixture fixture = new Fixture()) {
            RuntimeException failure = new IllegalStateException("close");
            fixture.failures.put("manager.close", failure);
            assertSame(failure, assertThrows(IllegalStateException.class, () ->
                    fixture.adapter.execute(manager -> null)));
            assertTrue(fixture.events.contains("transaction.commit"));
            assertFalse(fixture.events.contains("transaction.rollback"));
        }
    }

    @Test
    void shutdownFailureIsPropagatedAndFurtherOperationsAreRejected() throws Exception {
        try (Fixture fixture = new Fixture()) {
            RuntimeException failure = new IllegalStateException("factory.close");
            fixture.failures.put("factory.close", failure);
            assertSame(failure, assertThrows(IllegalStateException.class, fixture.adapter::close));
            assertThrows(IllegalStateException.class, () -> fixture.adapter.execute(manager -> null));
            fixture.adapter.close();
            assertEquals(List.of("factory.close"), fixture.events);
        }
    }

    private static final class Fixture implements AutoCloseable {
        private final List<String> events = new ArrayList<>();
        private final Map<String, RuntimeException> failures = new HashMap<>();
        private final EntityManager manager;
        private final DatabaseAdapter adapter;
        private boolean active;

        private Fixture() throws ReflectiveOperationException {
            EntityTransaction transaction = proxy(EntityTransaction.class, (proxy, method, arguments) -> {
                if (method.getName().equals("begin")) {
                    active = true;
                }
                record("transaction." + method.getName());
                return switch (method.getName()) {
                    case "isActive" -> active;
                    case "commit", "rollback" -> {
                        active = false;
                        yield null;
                    }
                    default -> null;
                };
            });
            manager = proxy(EntityManager.class, (proxy, method, arguments) -> {
                record("manager." + method.getName());
                return method.getName().equals("getTransaction") ? transaction : null;
            });
            EntityManagerFactory factory = proxy(EntityManagerFactory.class, (proxy, method, arguments) -> {
                record("factory." + method.getName());
                return method.getName().equals("createEntityManager") ? manager : null;
            });
            var constructor = DatabaseAdapter.class.getDeclaredConstructor(EntityManagerFactory.class);
            constructor.setAccessible(true);
            adapter = constructor.newInstance(factory);
        }

        private void record(String event) {
            events.add(event);
            RuntimeException failure = failures.get(event);
            if (failure != null) {
                throw failure;
            }
        }

        @Override
        public void close() {
            adapter.close();
        }
    }

    private static <T> T proxy(Class<T> type, InvocationHandler handler) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, handler));
    }
}
