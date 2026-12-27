import com.foodrescue.server.persistence.Notification;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Predicate;

/**
 * The publisher of the Observer pattern (DEV-08).
 * Controllers call notifySubscribers(...) when something happens to a donation;
 * the publisher doesn't know who is listening, it just hands the notification to
 * every subscriber, and each subscriber decides whether it concerns it.
 * Thread-safe: OCSF serves every client on its own thread.
 */
public class MessagePublisher implements Publisher {
    private static final System.Logger LOGGER = System.getLogger(MessagePublisher.class.getName());

    private ArrayList<Subscriber> subscribers;
    private ArrayList<Notification> notificationHistory;

    public MessagePublisher() {
        this(new ArrayList<>(), new ArrayList<>());
    }

    public MessagePublisher(ArrayList<Subscriber> subscribers, ArrayList<Notification> notificationHistory) {
        this.subscribers = subscribers == null ? new ArrayList<>() : subscribers;
        this.notificationHistory = notificationHistory == null ? new ArrayList<>() : notificationHistory;
    }

    public synchronized ArrayList<Subscriber> getSubscribers() { return new ArrayList<>(subscribers); }
    public synchronized void setSubscribers(ArrayList<Subscriber> subscribers) { this.subscribers = new ArrayList<>(subscribers); }
    // TODO(DEV-02): keep the history in the notifications table instead of in memory.
    public synchronized ArrayList<Notification> getNotificationHistory() { return new ArrayList<>(notificationHistory); }
    public synchronized void setNotificationHistory(ArrayList<Notification> notificationHistory) { this.notificationHistory = new ArrayList<>(notificationHistory); }

    @Override
    public synchronized void subscribe(Subscriber subscriber) {
        Objects.requireNonNull(subscriber, "subscriber");
        if (!subscribers.contains(subscriber)) {
            subscribers.add(subscriber);
        }
    }

    @Override
    public synchronized void unsubscribe(Subscriber subscriber) {
        subscribers.remove(subscriber);
    }

    /** Removes every subscriber matching the condition, e.g. all subscribers of a client that disconnected. */
    public synchronized void unsubscribeIf(Predicate<Subscriber> condition) {
        subscribers.removeIf(condition);
    }

    @Override
    public void notifySubscribers(Notification notification) {
        Objects.requireNonNull(notification, "notification");
        List<Subscriber> current;
        synchronized (this) {
            notificationHistory.add(notification);
            current = new ArrayList<>(subscribers); // copy, so subscribing during delivery is safe
        }
        for (Subscriber subscriber : current) {
            try {
                subscriber.update(notification);
            } catch (RuntimeException failure) {
                // One broken subscriber must not stop the others from being notified.
                LOGGER.log(System.Logger.Level.WARNING, "A subscriber failed to handle a notification.");
            }
        }
    }
}
