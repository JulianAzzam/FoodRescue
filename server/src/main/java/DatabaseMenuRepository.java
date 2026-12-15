import com.foodrescue.common.Menu;
import com.foodrescue.common.MenuItem;
import com.foodrescue.common.Restaurant;
import com.foodrescue.server.persistence.DatabaseAdapter;
import jakarta.persistence.EntityManager;

import java.util.ArrayList;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;

/**
 * Stores menus in the database through the team's DatabaseAdapter (DEV-02).
 * Every method is one transaction. Lazy lists (the menu's items, each item's
 * allergens and ingredients) are loaded before the transaction ends, because
 * the returned objects are used after the EntityManager is closed.
 */
public class DatabaseMenuRepository implements MenuRepository {

    /** Runs one unit of work in a database transaction. */
    public interface Transactions {
        <T> T run(Function<EntityManager, T> work);
    }

    private final Transactions transactions;

    /** Uses the shared DatabaseAdapter, created on first use (not when the server starts). */
    public DatabaseMenuRepository() {
        this(new Transactions() {
            @Override
            public <T> T run(Function<EntityManager, T> work) {
                return DatabaseAdapter.getInstance().execute(work);
            }
        });
    }

    public DatabaseMenuRepository(Transactions transactions) {
        this.transactions = Objects.requireNonNull(transactions, "transactions");
    }

    @Override
    public Menu findOrCreateMenu(UUID restaurantId) {
        return transactions.run(em -> loaded(menuOf(em, restaurantId)));
    }

    @Override
    public MenuItem findItem(UUID itemId) {
        return transactions.run(em -> {
            MenuItem item = em.find(MenuItem.class, itemId);
            return item == null ? null : loaded(item);
        });
    }

    @Override
    public MenuItem addItem(UUID restaurantId, MenuItem item) {
        return transactions.run(em -> {
            Menu menu = menuOf(em, restaurantId);
            menu.addItem(item);
            em.persist(item);
            return item;
        });
    }

    @Override
    public MenuItem updateItem(UUID restaurantId, UUID itemId, MenuItem changes) {
        return transactions.run(em -> {
            Menu menu = menuOf(em, restaurantId);
            MenuItem existing = em.find(MenuItem.class, itemId);
            if (!belongsTo(existing, menu)) {
                return null;
            }
            MenuRepository.copyDetails(changes, existing);
            return loaded(existing);
        });
    }

    @Override
    public boolean removeItem(UUID restaurantId, UUID itemId) {
        return transactions.run(em -> {
            Menu menu = menuOf(em, restaurantId);
            MenuItem existing = em.find(MenuItem.class, itemId);
            if (!belongsTo(existing, menu)) {
                return false;
            }
            menu.removeItem(existing);
            em.remove(existing);
            return true;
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
}
