import com.foodrescue.common.MenuItem;
import com.foodrescue.server.persistence.DatabaseAdapter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class MenuControllerTest {

    private DatabaseAdapter database;
    private MenuController controller;
    private UUID restaurantId;

    // Runs before EVERY test: a fresh, empty test database with one restaurant in it
    @BeforeEach
    void setUp() {
        database = MenuTestDatabase.open();
        controller = new MenuController(database);
        restaurantId = MenuTestDatabase.addRestaurant(database);
    }

    @AfterEach
    void tearDown() {
        database.close();
    }

    // Helper: build a simple menu item with just a name
    private MenuItem item(String name) {
        return new MenuItem(null, name, false, true, new ArrayList<>(), new ArrayList<>(), "Main");
    }

    // ---------- getMenu ----------

    @Test
    void newRestaurantGetsAnEmptyMenu() {
        assertTrue(controller.getMenu(restaurantId).getItems().isEmpty());
    }

    @Test
    void getMenuRejectsNullRestaurant() {
        assertThrows(IllegalArgumentException.class, () -> controller.getMenu(null));
    }

    // ---------- addMenuItem ----------

    @Test
    void addMenuItemSavesItemAndGivesItAnId() {
        MenuItem added = controller.addMenuItem(restaurantId, item("  Shawarma "));

        assertNotNull(added.getId());
        assertEquals("Shawarma", added.getName());   // spaces trimmed
        assertEquals(1, controller.getMenu(restaurantId).getItems().size());
    }

    @Test
    void addMenuItemRejectsBlankName() {
        assertThrows(IllegalArgumentException.class,
                () -> controller.addMenuItem(restaurantId, item("   ")));
    }

    @Test
    void addMenuItemRejectsNullItem() {
        assertThrows(IllegalArgumentException.class,
                () -> controller.addMenuItem(restaurantId, null));
    }

    @Test
    void addMenuItemRejectsDuplicateNameIgnoringCase() {
        controller.addMenuItem(restaurantId, item("Shawarma"));
        assertThrows(IllegalArgumentException.class,
                () -> controller.addMenuItem(restaurantId, item("shawarma")));
    }

    @Test
    void twoRestaurantsCanHaveTheSameItemName() {
        controller.addMenuItem(restaurantId, item("Shawarma"));
        UUID otherRestaurant = MenuTestDatabase.addRestaurant(database);
        assertDoesNotThrow(() -> controller.addMenuItem(otherRestaurant, item("Shawarma")));
    }

    // ---------- getMenuItem ----------

    @Test
    void getMenuItemFindsAddedItem() {
        MenuItem added = controller.addMenuItem(restaurantId, item("Falafel"));
        MenuItem found = controller.getMenuItem(added.getId());   // a fresh copy from the database
        assertEquals(added.getId(), found.getId());
        assertEquals("Falafel", found.getName());
    }

    @Test
    void getMenuItemRejectsUnknownId() {
        assertThrows(IllegalArgumentException.class,
                () -> controller.getMenuItem(UUID.randomUUID()));
    }

    // ---------- updateMenuItem ----------

    @Test
    void updateMenuItemChangesFieldsButKeepsId() {
        MenuItem added = controller.addMenuItem(restaurantId, item("Shawarma"));
        UUID id = added.getId();

        MenuItem changes = item(" Shawarma Plate ");
        changes.setCategory("Meat");
        MenuItem updated = controller.updateMenuItem(restaurantId, id, changes);

        assertEquals(id, updated.getId());
        assertEquals("Shawarma Plate", updated.getName());
        assertEquals("Meat", updated.getCategory());
    }

    @Test
    void updateMenuItemAllowsKeepingItsOwnName() {
        MenuItem added = controller.addMenuItem(restaurantId, item("Shawarma"));
        assertDoesNotThrow(
                () -> controller.updateMenuItem(restaurantId, added.getId(), item("SHAWARMA")));
    }

    @Test
    void updateMenuItemRejectsNameOfAnotherItem() {
        MenuItem shawarma = controller.addMenuItem(restaurantId, item("Shawarma"));
        controller.addMenuItem(restaurantId, item("Falafel"));

        assertThrows(IllegalArgumentException.class,
                () -> controller.updateMenuItem(restaurantId, shawarma.getId(), item("falafel")));
    }

    @Test
    void updateMenuItemRejectsUnknownItem() {
        assertThrows(IllegalArgumentException.class,
                () -> controller.updateMenuItem(restaurantId, UUID.randomUUID(), item("X")));
    }

    @Test
    void restaurantCannotUpdateAnotherRestaurantsItem() {
        MenuItem added = controller.addMenuItem(restaurantId, item("Shawarma"));
        assertThrows(IllegalArgumentException.class,
                () -> controller.updateMenuItem(MenuTestDatabase.addRestaurant(database), added.getId(), item("Hacked")));
    }

    // ---------- removeMenuItem ----------

    @Test
    void removeMenuItemDeletesIt() {
        MenuItem added = controller.addMenuItem(restaurantId, item("Salad"));
        controller.removeMenuItem(restaurantId, added.getId());

        assertTrue(controller.getMenu(restaurantId).getItems().isEmpty());
        assertThrows(IllegalArgumentException.class, () -> controller.getMenuItem(added.getId()));
    }

    @Test
    void removeMenuItemRejectsUnknownItem() {
        assertThrows(IllegalArgumentException.class,
                () -> controller.removeMenuItem(restaurantId, UUID.randomUUID()));
    }
}
