import com.foodrescue.common.communication.NotificationMessage;

/**
 * Where a subscriber sends its notifications. In the running system this is the
 * user's OCSF connection (ConnectionChannel); in tests it can be a simple list.
 * Keeping it an interface means subscribers don't depend on OCSF directly.
 */
public interface NotificationChannel {
    /** Delivers the message. Returns false if it could not be delivered (e.g. the client left). */
    boolean deliver(NotificationMessage message);
}
