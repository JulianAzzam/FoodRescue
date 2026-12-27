import com.foodrescue.common.*;
import com.foodrescue.common.enums.NotificationType;

import java.util.UUID;

/** Receives the notifications of one restaurant (reserved, picked up, delivered, expired...). */
public class RestaurantSubscriber extends UserSubscriber {
    private Restaurant restaurant;

    public RestaurantSubscriber(Restaurant restaurant, NotificationChannel channel) {
        super(restaurant.getId(), channel);
        this.restaurant = restaurant;
    }

    /** Used when only the id is known (subscription over OCSF, before DEV-01 login exists). */
    public RestaurantSubscriber(UUID restaurantId, NotificationChannel channel) {
        super(restaurantId, channel);
    }

    public Restaurant getRestaurant() { return restaurant; }
    public void setRestaurant(Restaurant restaurant) { this.restaurant = restaurant; }

    @Override
    protected boolean acceptsBroadcast(NotificationType type) {
        return false; // restaurants only get notifications addressed to them
    }
}
