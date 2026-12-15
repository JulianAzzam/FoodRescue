import com.foodrescue.common.*;

import java.util.Objects;
import java.util.UUID;

/**
 * Control class for DEV-05 (restaurant menu management, SUC-9 and SUC-10).
 * Holds the business rules; storage is done by a MenuRepository
 * (the database in the running system, memory in the unit tests).
 */
public class MenuController {

    private final MenuRepository repository;

    /** The real system: menus are stored in the database (DEV-02). */
    public MenuController() {
        this(new DatabaseMenuRepository());
    }

    public MenuController(MenuRepository repository) {
        this.repository = Objects.requireNonNull(repository, "repository");
    }

    public Menu getMenu(UUID restaurantId) {
        if (restaurantId == null) {
            throw new IllegalArgumentException("Restaurant id is required");
        }
        return repository.findOrCreateMenu(restaurantId);
    }

    public MenuItem getMenuItem(UUID itemId) {
        if (itemId == null) {
            throw new IllegalArgumentException("Menu item id is required");
        }
        MenuItem item = repository.findItem(itemId);
        if (item == null) {
            throw new IllegalArgumentException("No menu item with id " + itemId);
        }
        return item;
    }

    public MenuItem addMenuItem(UUID restaurantId, MenuItem item) {
        // 1. Check the input
        if (item == null) {
            throw new IllegalArgumentException("Menu item is required");
        }
        String name = requireName(item);

        // 2. Rule: no two items with the same name in one menu
        Menu menu = getMenu(restaurantId);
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
        return repository.addItem(restaurantId, item);
    }

    public MenuItem updateMenuItem(UUID restaurantId, UUID itemId, MenuItem item) {
        // 1. Check the input
        if (itemId == null) {
            throw new IllegalArgumentException("Menu item id is required");
        }
        if (item == null) {
            throw new IllegalArgumentException("Menu item is required");
        }
        String name = requireName(item);

        // 2. The item must be in THIS restaurant's menu
        Menu menu = getMenu(restaurantId);
        boolean inThisMenu = false;
        for (MenuItem existing : menu.getItems()) {
            if (itemId.equals(existing.getId())) {
                inThisMenu = true;
            } else if (existing.getName().equalsIgnoreCase(name)) {
                // 3. Rule: the new name can't belong to a DIFFERENT item
                throw new IllegalArgumentException(
                        "The menu already has an item named " + existing.getName());
            }
        }
        if (!inThisMenu) {
            throw new IllegalArgumentException("No menu item with id " + itemId + " in this menu");
        }

        // 4. Save the new details (the id never changes)
        item.setName(name);
        MenuItem updated = repository.updateItem(restaurantId, itemId, item);
        if (updated == null) {
            throw new IllegalArgumentException("No menu item with id " + itemId + " in this menu");
        }
        return updated;
    }

    public void removeMenuItem(UUID restaurantId, UUID itemId) {
        if (itemId == null) {
            throw new IllegalArgumentException("Menu item id is required");
        }
        getMenu(restaurantId); // checks the restaurant id
        if (!repository.removeItem(restaurantId, itemId)) {
            throw new IllegalArgumentException("No menu item with id " + itemId + " in this menu");
        }
    }

    private static String requireName(MenuItem item) {
        if (item.getName() == null || item.getName().isBlank()) {
            throw new IllegalArgumentException("Menu item name is required");
        }
        return item.getName().trim();
    }
}
