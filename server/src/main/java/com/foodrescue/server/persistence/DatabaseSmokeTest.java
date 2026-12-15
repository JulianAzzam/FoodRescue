package com.foodrescue.server.persistence;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.Persistence;

public final class DatabaseSmokeTest {
    private DatabaseSmokeTest() { }

    public static void main(String[] args) throws jakarta.persistence.SchemaValidationException {
        try (EntityManagerFactory factory = Persistence.createEntityManagerFactory(
                "foodrescue", DatabaseConfiguration.fromEnvironment())) {
            try (EntityManager entityManager = factory.createEntityManager()) {
                Object result = entityManager.createNativeQuery("SELECT 1").getSingleResult();
                if (!(result instanceof Number number) || number.intValue() != 1) {
                    throw new IllegalStateException("Database connectivity check failed.");
                }
            }
            factory.getSchemaManager().validate();
            System.out.println("FoodRescue database connection and schema initialization succeeded.");
        }
    }
}
