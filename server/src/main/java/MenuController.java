import com.foodrescue.common.*;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class MenuController {

    // Temporary in-memory storage until DEV-02 (database) is ready.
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

    public MenuItem updateMenuItem(UUID restaurantId, UUID itemId, MenuItem item) { throw new UnsupportedOperationException(); }
    public void removeMenuItem(UUID restaurantId, UUID itemId) { throw new UnsupportedOperationException(); }
}
