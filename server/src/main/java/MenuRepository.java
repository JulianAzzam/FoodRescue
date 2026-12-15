import com.foodrescue.common.Menu;
import com.foodrescue.common.MenuItem;

import java.util.UUID;

/**
 * Where menus are stored (DEV-05). MenuController keeps the business rules and
 * only asks this interface to load and save. The real system uses the database
 * (DatabaseMenuRepository); the unit tests use InMemoryMenuRepository.
 */
public interface MenuRepository {

    /** The restaurant's menu with its items loaded; an empty menu is created the first time. */
    Menu findOrCreateMenu(UUID restaurantId);

    /** The item with this id in any menu, or null if there is none. */
    MenuItem findItem(UUID itemId);

    /** Saves a new item into the restaurant's menu and returns it. */
    MenuItem addItem(UUID restaurantId, MenuItem item);

    /** Copies the new details onto the item; returns null if the item is not in this restaurant's menu. */
    MenuItem updateItem(UUID restaurantId, UUID itemId, MenuItem changes);

    /** Removes the item; returns false if it is not in this restaurant's menu. */
    boolean removeItem(UUID restaurantId, UUID itemId);

    /** Copies every editable detail (the id and the menu never change). */
    static void copyDetails(MenuItem from, MenuItem to) {
        to.setName(from.getName());
        to.setCategory(from.getCategory());
        to.setKosher(from.isKosher());
        to.setHalal(from.isHalal());
        to.setAllergens(from.getAllergens());
        to.setIngredients(from.getIngredients());
    }
}
