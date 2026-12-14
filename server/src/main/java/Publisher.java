import com.foodrescue.server.persistence.Notification;

public interface Publisher {
    void subscribe(Subscriber subscriber);
    void unsubscribe(Subscriber subscriber);
    void notifySubscribers(Notification notification);
}
