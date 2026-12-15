package com.foodrescue.server.persistence;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.EntityTransaction;
import jakarta.persistence.Persistence;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;

import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Owns the server persistence factory. Each operation has its own transaction and
 * EntityManager. Returned entities are detached when the operation finishes.
 */
public final class DatabaseAdapter implements AutoCloseable {
    private static DatabaseAdapter instance;

    private final EntityManagerFactory factory;
    private final ReentrantReadWriteLock lifecycleLock = new ReentrantReadWriteLock(true);
    private boolean closed;

    private DatabaseAdapter(EntityManagerFactory factory) {
        this.factory = Objects.requireNonNull(factory, "factory");
    }

    public static DatabaseAdapter getInstance() {
        return getInstance(() -> Persistence.createEntityManagerFactory(
                "foodrescue", DatabaseConfiguration.fromEnvironment()));
    }

    static synchronized DatabaseAdapter getInstance(Supplier<EntityManagerFactory> factorySupplier) {
        if (instance == null) {
            DatabaseAdapter adapter = new DatabaseAdapter(factorySupplier.get());
            try {
                Runtime.getRuntime().addShutdownHook(
                        new Thread(adapter::close, "foodrescue-database-shutdown"));
            } catch (RuntimeException | Error failure) {
                try {
                    adapter.close();
                } catch (RuntimeException | Error cleanupFailure) {
                    if (cleanupFailure != failure) {
                        failure.addSuppressed(cleanupFailure);
                    }
                }
                throw failure;
            }
            instance = adapter;
        }
        return instance;
    }

    /**
     * Runs one transaction. Use the supplied EntityManager for all related work.
     * Do not close it, control its transaction, or call adapter operations here.
     */
    public <T> T execute(Function<EntityManager, T> operation) {
        Objects.requireNonNull(operation, "operation");
        if (lifecycleLock.getReadHoldCount() != 0) {
            throw new IllegalStateException("Use the supplied EntityManager inside an execute callback.");
        }
        lifecycleLock.readLock().lock();
        try {
            if (closed) {
                throw new IllegalStateException("com.foodrescue.server.persistence.DatabaseAdapter is closed.");
            }
            try (EntityManager entityManager = factory.createEntityManager()) {
                EntityTransaction transaction = entityManager.getTransaction();
                try {
                    transaction.begin();
                    T result = operation.apply(entityManager);
                    transaction.commit();
                    return result;
                } catch (RuntimeException | Error failure) {
                    try {
                        if (transaction.isActive()) {
                            transaction.rollback();
                        }
                    } catch (RuntimeException | Error rollbackFailure) {
                        if (rollbackFailure != failure) {
                            failure.addSuppressed(rollbackFailure);
                        }
                    }
                    throw failure;
                }
            }
        } finally {
            lifecycleLock.readLock().unlock();
        }
    }

    public <T> T create(T entity) {
        return execute(entityManager -> {
            entityManager.persist(entity);
            return entity;
        });
    }

    public <T> T read(Class<T> entityClass, UUID id) {
        return execute(entityManager -> entityManager.find(entityClass, id));
    }

    public <T> List<T> readAll(Class<T> entityClass) {
        return execute(entityManager -> {
            CriteriaBuilder builder = entityManager.getCriteriaBuilder();
            CriteriaQuery<T> query = builder.createQuery(entityClass);
            query.select(query.from(entityClass));
            return entityManager.createQuery(query).getResultList();
        });
    }

    /**
     * Returns the merged copy. Merge can insert an entity; this is not update-only.
     */
    public <T> T update(T entity) {
        return execute(entityManager -> entityManager.merge(entity));
    }

    public <T> boolean delete(Class<T> entityClass, UUID id) {
        return execute(entityManager -> {
            T entity = entityManager.find(entityClass, id);
            if (entity == null) {
                return false;
            }
            entityManager.remove(entity);
            return true;
        });
    }

    /**
     * Waits for active operations, closes the factory and rejects later work.
     * Stop accepting server requests before calling this method.
     */
    @Override
    public void close() {
        if (lifecycleLock.getReadHoldCount() != 0) {
            throw new IllegalStateException("Do not close com.foodrescue.server.persistence.DatabaseAdapter inside an execute callback.");
        }
        lifecycleLock.writeLock().lock();
        try {
            if (!closed) {
                closed = true;
                factory.close();
            }
        } finally {
            lifecycleLock.writeLock().unlock();
        }
    }
}
