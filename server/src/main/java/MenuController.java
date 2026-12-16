import com.foodrescue.common.*;
import com.foodrescue.server.persistence.DatabaseAdapter;
import jakarta.persistence.EntityManager;

import java.util.ArrayList;
import java.util.UUID;

/**
 * Control class for DEV-05 (restaurant menu management, SUC-9 and SUC-10).
 * Holds the business rules and saves menus through the team's DatabaseAdapter (DEV-02).
 *
 * Every public method is ONE database transaction (DatabaseAdapter.execute), so a check
 * and the change that follows it happen together. Lazy lists (the menu's items, each
 * item's allergens and ingredients) are loaded before the transaction ends, because the
 * returned objects are used after the EntityManager is closed.
 */
public class MenuController {

    private final DatabaseAdapter database;

    /** The real system: uses the shared DatabaseAdapter, opened on first use (not when the server starts). */
    public MenuController() {
        this(null);
    }

    /** Tests pass their own adapter connected to a test database. */
    public MenuController(DatabaseAdapter database) {
        this.database = database;
    }

    private DatabaseAdapter db() {
        return database != null ? database : DatabaseAdapter.getInstance();
    }

    public Menu getMenu(UUID restaurantId) {
        requireRestaurantId(restaurantId);
        return db().execute(em -> loaded(menuOf(em, restaurantId)));
    }

    public MenuItem getMenuItem(UUID itemId) {
        if (itemId == null) {
            throw new IllegalArgumentException("Menu item id is required");
        }
        return db().execute(em -> {
            MenuItem item = em.find(MenuItem.class, itemId);
            if (item == null) {
                throw new IllegalArgumentException("No menu item with id " + itemId);
            }
            return loaded(item);
        });
    }

    public MenuItem addMenuItem(UUID restaurantId, MenuItem item) {
        // 1. Check the input
        requireRestaurantId(restaurantId);
        if (item == null) {
            throw new IllegalArgumentException("Menu item is required");
        }
        String name = requireName(item);

        return db().execute(em -> {
            // 2. Rule: no two items with the same name in one menu
            Menu menu = menuOf(em, restaurantId);
            for (MenuItem existing : menu.getItems()) {
                if (existing.getName().equalsIgnoreCase(name)) {
                    throw new IllegalArgumentException(
                            "The menu already has an item named " + existing.getName());
                }
            }

            // 3. Give it an id (UUID v4, as the README asks) and save it
            if (item.getId() == null) {
                item.setId(UUID.randomUUID());
            }
            item.setName(name);
            menu.addItem(item);
            em.persist(item);
            return item;
        });
    }

    public MenuItem updateMenuItem(UUID restaurantId, UUID itemId, MenuItem item) {
        // 1. Check the input
        requireRestaurantId(restaurantId);
        if (itemId == null) {
            throw new IllegalArgumentException("Menu item id is required");
        }
        if (item == null) {
            throw new IllegalArgumentException("Menu item is required");
        }
        String name = requireName(item);

        return db().execute(em -> {
            // 2. The item must be in THIS restaurant's menu
            Menu menu = menuOf(em, restaurantId);
            MenuItem stored = em.find(MenuItem.class, itemId);
            if (!belongsTo(stored, menu)) {
                throw new IllegalArgumentException("No menu item with id " + itemId + " in this menu");
            }

            // 3. Rule: the new name can't belong to a DIFFERENT item
            for (MenuItem existing : menu.getItems()) {
                if (!itemId.equals(existing.getId()) && existing.getName().equalsIgnoreCase(name)) {
                    throw new IllegalArgumentException(
                            "The menu already has an item named " + existing.getName());
                }
            }

            // 4. Save the new details (the id never changes)
            stored.setName(name);
            stored.setCategory(item.getCategory());
            stored.setKosher(item.isKosher());
            stored.setHalal(item.isHalal());
            stored.setAllergens(new ArrayList<>(item.getAllergens()));
            stored.setIngredients(new ArrayList<>(item.getIngredients()));
            return loaded(stored);
        });
    }

    public void removeMenuItem(UUID restaurantId, UUID itemId) {
        requireRestaurantId(restaurantId);
        if (itemId == null) {
            throw new IllegalArgumentException("Menu item id is required");
        }
        db().execute(em -> {
            Menu menu = menuOf(em, restaurantId);
            MenuItem stored = em.find(MenuItem.class, itemId);
            if (!belongsTo(stored, menu)) {
                throw new IllegalArgumentException("No menu item with id " + itemId + " in this menu");
            }
            menu.removeItem(stored);
            em.remove(stored);
            return null;
        });
    }

    // ---------- helpers ----------

    /** The restaurant's menu; creates and links an empty one if it has none yet. */
    private static Menu menuOf(EntityManager em, UUID restaurantId) {
        Restaurant restaurant = em.find(Restaurant.class, restaurantId);
        if (restaurant == null) {
            throw new IllegalArgumentException("No restaurant with id " + restaurantId);
        }
        Menu menu = restaurant.getMenu();
        if (menu == null) {
            menu = new Menu(new ArrayList<>(), false, false);
            em.persist(menu);
            restaurant.setMenu(menu);
        }
        return menu;
    }

    private static boolean belongsTo(MenuItem item, Menu menu) {
        return item != null && item.getMenu() != null && menu.getId().equals(item.getMenu().getId());
    }

    private static Menu loaded(Menu menu) {
        for (MenuItem item : menu.getItems()) {
            loaded(item);
        }
        return menu;
    }

    private static MenuItem loaded(MenuItem item) {
        item.getAllergens().size();
        item.getIngredients().size();
        return item;
    }

    private static void requireRestaurantId(UUID restaurantId) {
        if (restaurantId == null) {
            throw new IllegalArgumentException("Restaurant id is required");
        }
    }

    private static String requireName(MenuItem item) {
        if (item.getName() == null || item.getName().isBlank()) {
            throw new IllegalArgumentException("Menu item name is required");
        }
        return item.getName().trim();
    }
}
