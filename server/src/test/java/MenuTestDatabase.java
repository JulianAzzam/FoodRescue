import com.foodrescue.common.Restaurant;
import com.foodrescue.common.enums.AccountStatus;
import com.foodrescue.server.persistence.DatabaseAdapter;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.Persistence;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;

/**
 * A private DatabaseAdapter on a fresh in-memory H2 database, for the DEV-05 menu tests.
 * Built the same way as DatabaseAdapterFailureTest builds its adapter, so it never touches
 * the shared DatabaseAdapter singleton that DatabaseAdapterIntegrationTest checks.
 */
final class MenuTestDatabase {

    private MenuTestDatabase() {
    }

    static DatabaseAdapter open() {
        EntityManagerFactory factory = Persistence.createEntityManagerFactory("foodrescue", Map.of(
                "jakarta.persistence.jdbc.driver", "org.h2.Driver",
                "jakarta.persistence.jdbc.url",
                "jdbc:h2:mem:foodrescue_menu_" + UUID.randomUUID() + ";NON_KEYWORDS=VALUE",
                "jakarta.persistence.jdbc.user", "sa",
                "jakarta.persistence.jdbc.password", "",
                "hibernate.dialect", "org.hibernate.dialect.H2Dialect",
                "hibernate.hbm2ddl.auto", "create-drop"));
        try {
            var constructor = DatabaseAdapter.class.getDeclaredConstructor(EntityManagerFactory.class);
            constructor.setAccessible(true);
            return constructor.newInstance(factory);
        } catch (ReflectiveOperationException e) {
            factory.close();
            throw new IllegalStateException("Could not create a test DatabaseAdapter", e);
        }
    }

    /** Saves a restaurant (with no menu yet) and returns its id. */
    static UUID addRestaurant(DatabaseAdapter database) {
        UUID id = UUID.randomUUID();
        database.create(new Restaurant(id, id + "@test.com", "hash", "Restaurant",
                LocalDateTime.now(), LocalDateTime.now(), "0500000000", null,
                AccountStatus.ACCEPTED, null, null));
        return id;
    }
}
