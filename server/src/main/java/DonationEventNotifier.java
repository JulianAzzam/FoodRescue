import com.foodrescue.common.Donation;
import com.foodrescue.common.User;
import com.foodrescue.common.enums.DonationStatus;
import com.foodrescue.common.enums.NotificationType;
import com.foodrescue.server.persistence.Notification;

import java.util.Objects;
import java.util.UUID;

/**
 * Turns donation business events into notifications (DEV-08).
 * The donation controllers (DEV-06, DEV-07, DEV-09) call these methods when a status
 * changes, instead of contacting each actor themselves.
 */
public class DonationEventNotifier {
    private final Publisher publisher;

    public DonationEventNotifier(Publisher publisher) {
        this.publisher = Objects.requireNonNull(publisher, "publisher");
    }

    /** A restaurant published a donation: tell all organizations (broadcast). */
    public void donationPublished(Donation donation, User restaurant) {
        publish(null, restaurant, donation, NotificationType.NEW_DONATION, "A new donation is available.");
    }

    /** Open assignment: offer the task to volunteers (broadcast; volunteers filter it). */
    public void taskOffered(Donation donation, User organization) {
        publish(null, organization, donation, NotificationType.VOLUNTEER_TASK_OFFERED, "A delivery task is available.");
    }

    /** A status change addressed to one user (restaurant, organization or volunteer). */
    public void statusChanged(Donation donation, User to, User from, String text) {
        publish(Objects.requireNonNull(to, "to"), from, donation, typeFor(donation.getStatus()), text);
    }

    /** A private notification of a specific type, for example VOLUNTEER_ASSIGNED. */
    public void send(Donation donation, User to, User from, NotificationType type, String text) {
        publish(Objects.requireNonNull(to, "to"), from, donation, Objects.requireNonNull(type, "type"), text);
    }

    /** One of the 3 reminders for a missing final confirmation (sent only to whoever hasn't confirmed). */
    public void confirmationReminder(Donation donation, User to) {
        publish(Objects.requireNonNull(to, "to"), null, donation, NotificationType.CONFIRMATION_REMINDER,
                "Please confirm the delivery.");
    }

    /** Which notification type matches a donation status. */
    public static NotificationType typeFor(DonationStatus status) {
        if (status == null) {
            throw new IllegalArgumentException("Donation has no status.");
        }
        return switch (status) {
            case AVAILABLE -> NotificationType.NEW_DONATION;
            case PENDING_ASSIGNMENT, RESERVED -> NotificationType.DONATION_ACCEPTED;
            case IN_TRANSIT -> NotificationType.DONATION_PICKED_UP;
            case ON_HOLD -> NotificationType.DELIVERY_ON_HOLD;
            case AWAITING_CONFIRMATION -> NotificationType.CONFIRMATION_REMINDER;
            case DELIVERED -> NotificationType.DONATION_DELIVERED;
            case CANCELLED -> NotificationType.DONATION_CANCELLED;
            case EXPIRED -> NotificationType.DONATION_EXPIRED;
            case INCOMPLETE -> NotificationType.DONATION_INCOMPLETE;
            case BLOCKED, PERMANENTLY_CLOSED -> NotificationType.DONATION_BLOCKED;
        };
    }

    private void publish(User to, User from, Donation donation, NotificationType type, String text) {
        Objects.requireNonNull(donation, "donation");
        publisher.notifySubscribers(new Notification(UUID.randomUUID(), to, from, text, donation.getStatus(), type));
    }
}
