import com.foodrescue.server.persistence.Notification;

public interface Subscriber {
    void update(Notification notification);
}
