import com.foodrescue.common.*;
import java.util.UUID;

public class MenuController {
    public MenuController() { }

    public Menu getMenu(UUID restaurantId) { throw new UnsupportedOperationException(); }
    public MenuItem getMenuItem(UUID itemId) { throw new UnsupportedOperationException(); }
    public MenuItem addMenuItem(UUID restaurantId, MenuItem item) { throw new UnsupportedOperationException(); }
    public MenuItem updateMenuItem(UUID restaurantId, UUID itemId, MenuItem item) { throw new UnsupportedOperationException(); }
    public void removeMenuItem(UUID restaurantId, UUID itemId) { throw new UnsupportedOperationException(); }
}
