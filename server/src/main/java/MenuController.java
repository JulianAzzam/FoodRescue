import com.foodrescue.common.*;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class MenuController {

    // TODO(DEV-02): temporary in-memory storage.
    // Replace this map with database access (DatabaseAdapter / Hibernate)
    // when DEV-02 is ready. Only two places touch this map:
    // getMenu() and getMenuItem(). Change those two and the rest works.
    // Key: restaurant id, value: that restaurant's menu.
    private final Map<UUID, Menu> menus = new HashMap<>();

    public MenuController() { }

    public Menu getMenu(UUID restaurantId) {
        if (restaurantId == null) {
            throw new IllegalArgumentException("Restaurant id is required");
        }
        // A restaurant that has no menu yet gets an empty one.
        return menus.computeIfAbsent(restaurantId,
                id -> new Menu(new ArrayList<>(), false, false));
    }

    public MenuItem getMenuItem(UUID itemId) {
        // 1. Check the input
        if (itemId == null) {
            throw new IllegalArgumentException("Menu item id is required");
        }

        // 2. Look through every restaurant's menu for the item
        for (Menu menu : menus.values()) {
            for (MenuItem existing : menu.getItems()) {
                if (itemId.equals(existing.getId())) {
                    return existing;
                }
            }
        }

        // 3. Not found anywhere
        throw new IllegalArgumentException("No menu item with id " + itemId);
    }

    public MenuItem addMenuItem(UUID restaurantId, MenuItem item) {
        // 1. Check the input
        if (item == null) {
            throw new IllegalArgumentException("Menu item is required");
        }
        if (item.getName() == null || item.getName().isBlank()) {
            throw new IllegalArgumentException("Menu item name is required");
        }
        String name = item.getName().trim();

        // 2. Find the restaurant's menu
        Menu menu = getMenu(restaurantId);

        // 3. Rule: no two items with the same name in one menu
        for (MenuItem existing : menu.getItems()) {
            if (existing.getName().equalsIgnoreCase(name)) {
                throw new IllegalArgumentException(
                        "The menu already has an item named " + existing.getName());
            }
        }

        // 4. Give it an id (UUID v4, as the README asks) and save it
        if (item.getId() == null) {
            item.setId(UUID.randomUUID());
        }
        item.setName(name);
        menu.getItems().add(item);
        return item;
    }

    public MenuItem updateMenuItem(UUID restaurantId, UUID itemId, MenuItem item) {
        // 1. Check the input
        if (itemId == null) {
            throw new IllegalArgumentException("Menu item id is required");
        }
        if (item == null) {
            throw new IllegalArgumentException("Menu item is required");
        }
        if (item.getName() == null || item.getName().isBlank()) {
            throw new IllegalArgumentException("Menu item name is required");
        }
        String name = item.getName().trim();

        // 2. Find the item in THIS restaurant's menu
        Menu menu = getMenu(restaurantId);
        MenuItem existing = findInMenu(menu, itemId);
        if (existing == null) {
            throw new IllegalArgumentException("No menu item with id " + itemId + " in this menu");
        }

        // 3. Rule: the new name can't belong to a DIFFERENT item
        //    (keeping the item's own name is fine)
        for (MenuItem other : menu.getItems()) {
            if (!other.getId().equals(itemId) && other.getName().equalsIgnoreCase(name)) {
                throw new IllegalArgumentException(
                        "The menu already has an item named " + other.getName());
            }
        }

        // 4. Copy the new values onto the existing item (the id never changes)
        existing.setName(name);
        existing.setCategory(item.getCategory());
        existing.setKosher(item.isKosher());
        existing.setHalal(item.isHalal());
        existing.setAllergens(item.getAllergens());
        existing.setIngredients(item.getIngredients());
        return existing;
    }

    public void removeMenuItem(UUID restaurantId, UUID itemId) {
        if (itemId == null) {
            throw new IllegalArgumentException("Menu item id is required");
        }
        Menu menu = getMenu(restaurantId);
        boolean removed = menu.getItems().removeIf(i -> itemId.equals(i.getId()));
        if (!removed) {
            throw new IllegalArgumentException("No menu item with id " + itemId + " in this menu");
        }
    }

    // Helper: find an item by id inside one menu, or null if it isn't there
    private MenuItem findInMenu(Menu menu, UUID itemId) {
        for (MenuItem i : menu.getItems()) {
            if (itemId.equals(i.getId())) {
                return i;
            }
        }
        return null;
    }
}
