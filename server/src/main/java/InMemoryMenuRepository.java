import com.foodrescue.common.Menu;
import com.foodrescue.common.MenuItem;

import java.util.ArrayList;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Keeps menus in memory. Used by the unit tests, so they run without a database. */
public class InMemoryMenuRepository implements MenuRepository {
    private final Map<UUID, Menu> menus = new ConcurrentHashMap<>();

    @Override
    public synchronized Menu findOrCreateMenu(UUID restaurantId) {
        return menus.computeIfAbsent(restaurantId, id -> new Menu(new ArrayList<>(), false, false));
    }

    @Override
    public synchronized MenuItem findItem(UUID itemId) {
        for (Menu menu : menus.values()) {
            MenuItem item = find(menu, itemId);
            if (item != null) {
                return item;
            }
        }
        return null;
    }

    @Override
    public synchronized MenuItem addItem(UUID restaurantId, MenuItem item) {
        findOrCreateMenu(restaurantId).addItem(item);
        return item;
    }

    @Override
    public synchronized MenuItem updateItem(UUID restaurantId, UUID itemId, MenuItem changes) {
        MenuItem existing = find(findOrCreateMenu(restaurantId), itemId);
        if (existing != null) {
            MenuRepository.copyDetails(changes, existing);
        }
        return existing;
    }

    @Override
    public synchronized boolean removeItem(UUID restaurantId, UUID itemId) {
        Menu menu = findOrCreateMenu(restaurantId);
        MenuItem existing = find(menu, itemId);
        if (existing == null) {
            return false;
        }
        menu.removeItem(existing);
        return true;
    }

    private static MenuItem find(Menu menu, UUID itemId) {
        for (MenuItem item : menu.getItems()) {
            if (itemId.equals(item.getId())) {
                return item;
            }
        }
        return null;
    }
}
