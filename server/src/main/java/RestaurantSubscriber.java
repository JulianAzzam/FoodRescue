import com.foodrescue.common.*;
public class RestaurantSubscriber implements Subscriber {
    private Restaurant restaurant;

    public RestaurantSubscriber(Restaurant restaurant) {
        this.restaurant = restaurant;
    }

    public Restaurant getRestaurant() { return restaurant; }
    public void setRestaurant(Restaurant restaurant) { this.restaurant = restaurant; }
    @Override
    public void update(Notification notification) { throw new UnsupportedOperationException("Not implemented"); }
}
