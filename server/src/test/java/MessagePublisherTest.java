import com.foodrescue.common.Donation;
import com.foodrescue.common.Organization;
import com.foodrescue.common.Restaurant;
import com.foodrescue.common.User;
import com.foodrescue.common.Volunteer;
import com.foodrescue.common.communication.NotificationMessage;
import com.foodrescue.common.enums.DonationStatus;
import com.foodrescue.common.enums.NotificationType;
import com.foodrescue.server.persistence.Notification;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.*;

class MessagePublisherTest {

    private MessagePublisher publisher;
    private Restaurant restaurant;
    private Organization organization;
    private Volunteer volunteer;
    private final List<NotificationMessage> restaurantInbox = new CopyOnWriteArrayList<>();
    private final List<NotificationMessage> organizationInbox = new CopyOnWriteArrayList<>();
    private final List<NotificationMessage> volunteerInbox = new CopyOnWriteArrayList<>();

    // A channel that just collects messages, so the tests need no network
    private static NotificationChannel into(List<NotificationMessage> inbox) {
        return message -> inbox.add(message);
    }

    @BeforeEach
    void setUp() {
        publisher = new MessagePublisher();
        restaurant = restaurant();
        organization = organization();
        volunteer = volunteer();
        publisher.subscribe(new RestaurantSubscriber(restaurant, into(restaurantInbox)));
        publisher.subscribe(new OrganizationSubscriber(organization, into(organizationInbox)));
        publisher.subscribe(new VolunteerSubscriber(volunteer, into(volunteerInbox)));
    }

    // ---------- delivery rules ----------

    @Test
    void notificationAddressedToOneUserReachesOnlyThatUser() {
        publisher.notifySubscribers(notification(restaurant, NotificationType.DONATION_PICKED_UP));

        assertEquals(1, restaurantInbox.size());
        assertTrue(organizationInbox.isEmpty());
        assertTrue(volunteerInbox.isEmpty());
        assertEquals(NotificationType.DONATION_PICKED_UP, restaurantInbox.get(0).getType());
        assertEquals(restaurant.getId(), restaurantInbox.get(0).getRecipientId());
    }

    @Test
    void newDonationBroadcastReachesOrganizationsOnly() {
        publisher.notifySubscribers(notification(null, NotificationType.NEW_DONATION));

        assertEquals(1, organizationInbox.size());
        assertTrue(restaurantInbox.isEmpty());
        assertTrue(volunteerInbox.isEmpty());
        assertTrue(organizationInbox.get(0).isBroadcast());
    }

    @Test
    void taskOfferBroadcastReachesVolunteersOnly() {
        publisher.notifySubscribers(notification(null, NotificationType.VOLUNTEER_TASK_OFFERED));

        assertEquals(1, volunteerInbox.size());
        assertTrue(restaurantInbox.isEmpty());
        assertTrue(organizationInbox.isEmpty());
    }

    @Test
    void notificationForAnUnknownUserReachesNobody() {
        publisher.notifySubscribers(notification(restaurant(), NotificationType.DONATION_EXPIRED));

        assertTrue(restaurantInbox.isEmpty());
        assertTrue(organizationInbox.isEmpty());
        assertTrue(volunteerInbox.isEmpty());
    }

    // ---------- subscribe / unsubscribe ----------

    @Test
    void unsubscribedUserNoLongerReceivesNotifications() {
        Subscriber restaurantSubscriber = publisher.getSubscribers().get(0);
        publisher.unsubscribe(restaurantSubscriber);

        publisher.notifySubscribers(notification(restaurant, NotificationType.DONATION_DELIVERED));

        assertTrue(restaurantInbox.isEmpty());
        assertEquals(2, publisher.getSubscribers().size());
    }

    @Test
    void subscribingTheSameSubscriberTwiceDeliversOnce() {
        Subscriber first = publisher.getSubscribers().get(0);
        publisher.subscribe(first);

        publisher.notifySubscribers(notification(restaurant, NotificationType.DONATION_DELIVERED));

        assertEquals(1, restaurantInbox.size());
        assertEquals(3, publisher.getSubscribers().size());
    }

    @Test
    void subscribeRejectsNull() {
        assertThrows(NullPointerException.class, () -> publisher.subscribe(null));
    }

    @Test
    void notifyRejectsNull() {
        assertThrows(NullPointerException.class, () -> publisher.notifySubscribers(null));
    }

    // ---------- robustness and history ----------

    @Test
    void failingSubscriberDoesNotStopTheOthers() {
        publisher.subscribe(notification -> { throw new IllegalStateException("broken screen"); });

        publisher.notifySubscribers(notification(null, NotificationType.NEW_DONATION));

        assertEquals(1, organizationInbox.size());
    }

    @Test
    void everyPublishedNotificationIsKeptInTheHistory() {
        publisher.notifySubscribers(notification(restaurant, NotificationType.DONATION_ACCEPTED));
        publisher.notifySubscribers(notification(null, NotificationType.NEW_DONATION));

        ArrayList<Notification> history = publisher.getNotificationHistory();
        assertEquals(2, history.size());
        assertEquals(NotificationType.DONATION_ACCEPTED, history.get(0).getType());
    }

    // ---------- business events ----------

    @Test
    void donationEventsAreTurnedIntoTheRightNotifications() {
        DonationEventNotifier events = new DonationEventNotifier(publisher);
        Donation donation = donation(DonationStatus.AVAILABLE);

        events.donationPublished(donation, restaurant);
        donation.setStatus(DonationStatus.IN_TRANSIT);
        events.statusChanged(donation, restaurant, volunteer, "Your donation was picked up.");
        events.confirmationReminder(donation, organization);

        assertEquals(NotificationType.NEW_DONATION, organizationInbox.get(0).getType());
        assertEquals(NotificationType.DONATION_PICKED_UP, restaurantInbox.get(0).getType());
        assertEquals(DonationStatus.IN_TRANSIT, restaurantInbox.get(0).getStage());
        assertEquals(volunteer.getId(), restaurantInbox.get(0).getSenderId());
        assertEquals(NotificationType.CONFIRMATION_REMINDER, organizationInbox.get(1).getType());
    }

    @Test
    void everyDonationStatusHasANotificationType() {
        for (DonationStatus status : DonationStatus.values()) {
            assertNotNull(DonationEventNotifier.typeFor(status), status::name);
        }
    }

    // ---------- helpers ----------

    private static Notification notification(User to, NotificationType type) {
        return new Notification(UUID.randomUUID(), to, null, "test", DonationStatus.AVAILABLE, type);
    }

    private static Restaurant restaurant() {
        return new Restaurant(UUID.randomUUID(), "r@test.com", null, "Restaurant", null, null, null, null, null, null, null);
    }

    private static Organization organization() {
        return new Organization(UUID.randomUUID(), "o@test.com", null, "Food bank", null, null, null, null, null,
                null, null, null, null, new ArrayList<>());
    }

    private static Volunteer volunteer() {
        return new Volunteer(UUID.randomUUID(), "v@test.com", null, "Volunteer", null, null, null, null, null, null, null);
    }

    private static Donation donation(DonationStatus status) {
        return new Donation(UUID.randomUUID(), null, null, null, new ArrayList<>(), status, null, null, null,
                null, null, null, null, null, null, null, null, null, null, null);
    }
}
