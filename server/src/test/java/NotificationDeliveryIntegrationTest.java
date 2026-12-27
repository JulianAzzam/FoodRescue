import com.foodrescue.client.FoodRescueClient;
import com.foodrescue.common.Restaurant;
import com.foodrescue.common.User;
import com.foodrescue.common.communication.NotificationMessage;
import com.foodrescue.common.communication.Request;
import com.foodrescue.common.communication.RequestType;
import com.foodrescue.common.communication.Response;
import com.foodrescue.common.communication.SubscriberRole;
import com.foodrescue.common.enums.DonationStatus;
import com.foodrescue.common.enums.NotificationType;
import com.foodrescue.server.persistence.Notification;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.*;

/** DEV-08: notifications travel over OCSF to the right clients, with several clients connected. */
@Timeout(20)
class NotificationDeliveryIntegrationTest {
    private FoodRescueServer server;
    private final List<FoodRescueClient> clients = new ArrayList<>();

    @AfterEach
    void stop() throws Exception {
        for (FoodRescueClient client : clients) {
            client.close();
        }
        if (server != null) {
            server.shutdown();
        }
    }

    @Test
    void eachClientReceivesOnlyItsOwnNotifications() throws Exception {
        start();
        UUID restaurantId = UUID.randomUUID();
        UUID organizationId = UUID.randomUUID();
        UUID volunteerId = UUID.randomUUID();
        List<NotificationMessage> restaurantInbox = new CopyOnWriteArrayList<>();
        List<NotificationMessage> organizationInbox = new CopyOnWriteArrayList<>();
        List<NotificationMessage> volunteerInbox = new CopyOnWriteArrayList<>();
        subscribe(restaurantId, SubscriberRole.RESTAURANT, restaurantInbox);
        subscribe(organizationId, SubscriberRole.ORGANIZATION, organizationInbox);
        subscribe(volunteerId, SubscriberRole.VOLUNTEER, volunteerInbox);

        // a new donation is broadcast: only the organization should get it
        server.getPublisher().notifySubscribers(notification(null, NotificationType.NEW_DONATION));
        // a status change for the restaurant only
        server.getPublisher().notifySubscribers(notification(restaurant(restaurantId), NotificationType.DONATION_ACCEPTED));

        await(() -> organizationInbox.size() == 1 && restaurantInbox.size() == 1);
        Thread.sleep(200); // give any wrong delivery time to arrive
        assertEquals(NotificationType.NEW_DONATION, organizationInbox.get(0).getType());
        assertEquals(NotificationType.DONATION_ACCEPTED, restaurantInbox.get(0).getType());
        assertEquals(restaurantId, restaurantInbox.get(0).getRecipientId());
        assertTrue(volunteerInbox.isEmpty());
    }

    @Test
    void broadcastReachesEveryOrganizationThatIsConnected() throws Exception {
        start();
        List<NotificationMessage> first = new CopyOnWriteArrayList<>();
        List<NotificationMessage> second = new CopyOnWriteArrayList<>();
        subscribe(UUID.randomUUID(), SubscriberRole.ORGANIZATION, first);
        subscribe(UUID.randomUUID(), SubscriberRole.ORGANIZATION, second);

        server.getPublisher().notifySubscribers(notification(null, NotificationType.NEW_DONATION));

        await(() -> first.size() == 1 && second.size() == 1);
    }

    @Test
    void requestsStillWorkWhileNotificationsArrive() throws Exception {
        start();
        List<NotificationMessage> inbox = new CopyOnWriteArrayList<>();
        FoodRescueClient client = subscribe(UUID.randomUUID(), SubscriberRole.ORGANIZATION, inbox);

        server.getPublisher().notifySubscribers(notification(null, NotificationType.NEW_DONATION));
        Response ping = client.send(new Request(RequestType.PING, null)).get(5, TimeUnit.SECONDS);

        assertTrue(ping.isSuccess());
        await(() -> inbox.size() == 1);
    }

    @Test
    void unsubscribingOrDisconnectingRemovesTheSubscriber() throws Exception {
        start();
        List<NotificationMessage> inbox = new CopyOnWriteArrayList<>();
        FoodRescueClient leaving = subscribe(UUID.randomUUID(), SubscriberRole.ORGANIZATION, inbox);
        FoodRescueClient unsubscribing = subscribe(UUID.randomUUID(), SubscriberRole.VOLUNTEER, new ArrayList<>());
        await(() -> server.getPublisher().getSubscribers().size() == 2);

        assertTrue(unsubscribing.unsubscribeFromNotifications().get(5, TimeUnit.SECONDS).isSuccess());
        leaving.close();

        await(() -> server.getPublisher().getSubscribers().isEmpty());
    }

    @Test
    void invalidSubscriptionIsRefused() throws Exception {
        start();
        FoodRescueClient client = connect();

        Response response = client.send(new Request(RequestType.SUBSCRIBE_NOTIFICATIONS, "not a subscription"))
                .get(5, TimeUnit.SECONDS);

        assertFalse(response.isSuccess());
        assertTrue(server.getPublisher().getSubscribers().isEmpty());
    }

    // ---------- helpers ----------

    private void start() throws Exception {
        server = new FoodRescueServer("127.0.0.1", 0, new RequestDispatcher(), new MessagePublisher());
        server.listen();
    }

    private FoodRescueClient connect() throws Exception {
        FoodRescueClient client = new FoodRescueClient("127.0.0.1", server.getPort());
        clients.add(client);
        client.connect();
        return client;
    }

    private FoodRescueClient subscribe(UUID userId, SubscriberRole role, List<NotificationMessage> inbox) throws Exception {
        FoodRescueClient client = connect();
        client.addNotificationListener(inbox::add);
        CompletableFuture<Response> response = client.subscribeToNotifications(userId, role);
        assertTrue(response.get(5, TimeUnit.SECONDS).isSuccess());
        return client;
    }

    private static Notification notification(User to, NotificationType type) {
        return new Notification(UUID.randomUUID(), to, null, "test", DonationStatus.AVAILABLE, type);
    }

    private static Restaurant restaurant(UUID id) {
        return new Restaurant(id, "r@test.com", null, "Restaurant", null, null, null, null, null, null, null);
    }

    private static void await(BooleanSupplier condition) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!condition.getAsBoolean() && System.nanoTime() < deadline) {
            Thread.sleep(10);
        }
        assertTrue(condition.getAsBoolean(), "Expected notifications did not arrive");
    }
}
