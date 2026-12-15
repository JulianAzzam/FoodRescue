import com.foodrescue.common.Menu;
import com.foodrescue.common.MenuItem;
import com.foodrescue.common.Restaurant;
import com.foodrescue.common.enums.AccountStatus;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.EntityTransaction;
import jakarta.persistence.Persistence;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;

/**
 * DEV-05 against a real database (H2 in memory, the same mappings as MySQL).
 * Uses its own EntityManagerFactory, so it does not touch the shared DatabaseAdapter singleton.
 */
@Timeout(60)
class MenuDatabaseIntegrationTest {
    private EntityManagerFactory factory;
    private MenuController controller;
    private UUID restaurantId;

    @BeforeEach
    void setUp() {
        factory = Persistence.createEntityManagerFactory("foodrescue", Map.of(
                "jakarta.persistence.jdbc.driver", "org.h2.Driver",
                "jakarta.persistence.jdbc.url",
                "jdbc:h2:mem:foodrescue_menu_" + UUID.randomUUID() + ";NON_KEYWORDS=VALUE",
                "jakarta.persistence.jdbc.user", "sa",
                "jakarta.persistence.jdbc.password", "",
                "hibernate.dialect", "org.hibernate.dialect.H2Dialect",
                "hibernate.hbm2ddl.auto", "create-drop"));
        controller = new MenuController(new DatabaseMenuRepository(new DatabaseMenuRepository.Transactions() {
            @Override
            public <T> T run(Function<EntityManager, T> work) {
                return inTransaction(work);
            }
        }));
        restaurantId = UUID.randomUUID();
        inTransaction(em -> {
            em.persist(new Restaurant(restaurantId, restaurantId + "@test.com", "hash", "Restaurant",
                    LocalDateTime.now(), LocalDateTime.now(), "0500000000", null, AccountStatus.ACCEPTED, null, null));
            return null;
        });
    }

    @AfterEach
    void tearDown() {
        factory.close();
    }

    @Test
    void firstAccessCreatesAnEmptyMenuLinkedToTheRestaurant() {
        Menu menu = controller.getMenu(restaurantId);

        assertTrue(menu.getItems().isEmpty());
        UUID linkedMenuId = inTransaction(em -> em.find(Restaurant.class, restaurantId).getMenu().getId());
        assertEquals(menu.getId(), linkedMenuId);
        assertEquals(menu.getId(), controller.getMenu(restaurantId).getId()); // same menu the second time
    }

    @Test
    void addedItemIsSavedWithItsDetails() {
        MenuItem added = controller.addMenuItem(restaurantId,
                item(" Shawarma ", List.of("sesame"), List.of("chicken", "pita")));

        MenuItem stored = controller.getMenuItem(added.getId());
        assertEquals("Shawarma", stored.getName());
        assertEquals(List.of("sesame"), stored.getAllergens());
        assertEquals(List.of("chicken", "pita"), stored.getIngredients());
        assertEquals(1, controller.getMenu(restaurantId).getItems().size());
    }

    @Test
    void duplicateNameIsRefusedAgainstTheStoredMenu() {
        controller.addMenuItem(restaurantId, item("Shawarma", List.of(), List.of()));

        assertThrows(IllegalArgumentException.class,
                () -> controller.addMenuItem(restaurantId, item("SHAWARMA", List.of(), List.of())));
        assertEquals(1, controller.getMenu(restaurantId).getItems().size());
    }

    @Test
    void updateIsSavedAndKeepsTheId() {
        MenuItem added = controller.addMenuItem(restaurantId, item("Shawarma", List.of(), List.of("chicken")));
        MenuItem changes = item("Shawarma Plate", List.of("gluten"), List.of("chicken", "rice"));
        changes.setCategory("Meat");

        controller.updateMenuItem(restaurantId, added.getId(), changes);

        MenuItem stored = controller.getMenuItem(added.getId());
        assertEquals("Shawarma Plate", stored.getName());
        assertEquals("Meat", stored.getCategory());
        assertEquals(List.of("gluten"), stored.getAllergens());
        assertEquals(List.of("chicken", "rice"), stored.getIngredients());
    }

    @Test
    void removedItemIsDeletedFromTheDatabase() {
        MenuItem added = controller.addMenuItem(restaurantId, item("Salad", List.of(), List.of()));

        controller.removeMenuItem(restaurantId, added.getId());

        assertTrue(controller.getMenu(restaurantId).getItems().isEmpty());
        assertNull(inTransaction(em -> em.find(MenuItem.class, added.getId())));
        assertThrows(IllegalArgumentException.class, () -> controller.getMenuItem(added.getId()));
    }

    @Test
    void anotherRestaurantCannotChangeThisMenu() {
        UUID otherRestaurant = UUID.randomUUID();
        inTransaction(em -> {
            em.persist(new Restaurant(otherRestaurant, otherRestaurant + "@test.com", "hash", "Other",
                    LocalDateTime.now(), LocalDateTime.now(), "0500000001", null, AccountStatus.ACCEPTED, null, null));
            return null;
        });
        MenuItem added = controller.addMenuItem(restaurantId, item("Shawarma", List.of(), List.of()));

        assertThrows(IllegalArgumentException.class,
                () -> controller.updateMenuItem(otherRestaurant, added.getId(), item("Hacked", List.of(), List.of())));
        assertThrows(IllegalArgumentException.class,
                () -> controller.removeMenuItem(otherRestaurant, added.getId()));
        assertEquals("Shawarma", controller.getMenuItem(added.getId()).getName());
    }

    @Test
    void unknownRestaurantIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> controller.getMenu(UUID.randomUUID()));
    }

    // ---------- helpers ----------

    private <T> T inTransaction(Function<EntityManager, T> work) {
        try (EntityManager em = factory.createEntityManager()) {
            EntityTransaction transaction = em.getTransaction();
            transaction.begin();
            try {
                T result = work.apply(em);
                transaction.commit();
                return result;
            } catch (RuntimeException failure) {
                if (transaction.isActive()) {
                    transaction.rollback();
                }
                throw failure;
            }
        }
    }

    private static MenuItem item(String name, List<String> allergens, List<String> ingredients) {
        return new MenuItem(null, name, false, true, new ArrayList<>(allergens), new ArrayList<>(ingredients), "Main");
    }
}
