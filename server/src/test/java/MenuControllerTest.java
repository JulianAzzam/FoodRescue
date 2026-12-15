import com.foodrescue.common.MenuItem;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class MenuControllerTest {

    private MenuController controller;
    private UUID restaurantId;

    // Runs before EVERY test, so each test starts with a fresh, empty controller
    @BeforeEach
    void setUp() {
        controller = new MenuController(new InMemoryMenuRepository());
        restaurantId = UUID.randomUUID();
    }

    // Helper: build a simple menu item with jus            t a name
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
        assertDoesNotThrow(() -> controller.addMenuItem(UUID.randomUUID(), item("Shawarma")));
    }

    // ---------- getMenuItem ----------

    @Test
    void getMenuItemFindsAddedItem() {
        MenuItem added = controller.addMenuItem(restaurantId, item("Falafel"));
        assertSame(added, controller.getMenuItem(added.getId()));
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
                () -> controller.updateMenuItem(UUID.randomUUID(), added.getId(), item("Hacked")));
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
