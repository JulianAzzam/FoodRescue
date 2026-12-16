import com.foodrescue.common.User;
import com.foodrescue.common.communication.NotificationMessage;
import com.foodrescue.common.enums.NotificationType;
import com.foodrescue.server.persistence.Notification;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Common part of the three actor subscribers (Observer pattern, the "concrete observer").
 * Each subscriber stands for one logged-in user and decides for itself which notifications
 * concern it:
 *  - a notification addressed to this user  -> always delivered
 *  - a broadcast (no recipient)              -> delivered only if this kind of actor cares about it
 *  - a notification for someone else         -> ignored
 */
public abstract class UserSubscriber implements Subscriber {
    private final UUID userId;
    private final NotificationChannel channel;

    protected UserSubscriber(UUID userId, NotificationChannel channel) {
        this.userId = Objects.requireNonNull(userId, "userId");
        this.channel = Objects.requireNonNull(channel, "channel");
    }

    public UUID getUserId() { return userId; }
    public NotificationChannel getChannel() { return channel; }

    /** Which broadcast notifications this kind of actor wants. */
    protected abstract boolean acceptsBroadcast(NotificationType type);

    public boolean isInterestedIn(Notification notification) {
        User to = notification.getTo();
        if (to == null) {
            return acceptsBroadcast(notification.getType());
        }
        return userId.equals(to.getId());
    }

    @Override
    public void update(Notification notification) {
        if (notification != null && isInterestedIn(notification)) {
            channel.deliver(toMessage(notification));
        }
    }

    /** Converts the server-side entity into the small serializable message the client receives. */
    static NotificationMessage toMessage(Notification notification) {
        UUID id = notification.getId() != null ? notification.getId() : UUID.randomUUID();
        UUID recipient = notification.getTo() == null ? null : notification.getTo().getId();
        UUID sender = notification.getFrom() == null ? null : notification.getFrom().getId();
        return new NotificationMessage(id, recipient, sender, notification.getType(),
                notification.getStage(), notification.getUpdate(), Instant.now());
    }
}
