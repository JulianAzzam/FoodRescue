import com.foodrescue.client.DonationClient;
import com.foodrescue.client.FoodRescueClient;
import com.foodrescue.common.*;
import com.foodrescue.common.communication.*;
import com.foodrescue.common.enums.AccountStatus;
import com.foodrescue.common.enums.AssignmentMode;
import com.foodrescue.common.enums.NotificationType;
import com.foodrescue.common.enums.StorageRequirement;
import com.foodrescue.server.persistence.DatabaseAdapter;
import jakarta.persistence.Persistence;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static com.foodrescue.common.enums.DonationStatus.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * DEV-07 + DEV-08 end to end: real OCSF server, six logged-in and subscribed users.
 * Public messages reach everyone of the right role; private messages reach only the people involved.
 */
class DonationNotificationEndToEndTest {

    private static final Duration WAIT = Duration.ofSeconds(5);
    private static final Duration QUIET = Duration.ofMillis(400);

    @Test
    @Timeout(60)
    void donationEventsReachTheRightPeople() throws Exception {
        Clock clock = Clock.fixed(java.time.Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS),
                java.time.ZoneId.systemDefault());
        LocalDateTime now = LocalDateTime.now(clock);
        UUID restaurantId = UUID.randomUUID();
        UUID organizationId = UUID.randomUUID();
        UUID otherOrganizationId = UUID.randomUUID();
        UUID volunteerId = UUID.randomUUID();
        UUID otherVolunteerId = UUID.randomUUID();

        try (var database = new DatabaseAdapter(Persistence.createEntityManagerFactory("foodrescue", Map.of(
                "jakarta.persistence.jdbc.driver", "org.h2.Driver",
                "jakarta.persistence.jdbc.url", "jdbc:h2:mem:notifications_" + UUID.randomUUID() + ";NON_KEYWORDS=VALUE",
                "jakarta.persistence.jdbc.user", "sa",
                "jakarta.persistence.jdbc.password", "",
                "hibernate.dialect", "org.hibernate.dialect.H2Dialect",
                "hibernate.hbm2ddl.auto", "create-drop")))) {
            database.execute(em -> {
                Volunteer volunteer = new Volunteer(volunteerId, "v1@example.org", DonationTestSession.HASH, "Volunteer 1",
                        now, now, null, null, AccountStatus.ACCEPTED, null, null);
                em.persist(volunteer);
                Volunteer otherVolunteer = new Volunteer(otherVolunteerId, "v2@example.org", DonationTestSession.HASH,
                        "Volunteer 2", now, now, null, null, AccountStatus.ACCEPTED, null, null);
                em.persist(otherVolunteer);
                em.persist(new Organization(organizationId, "o1@example.org", DonationTestSession.HASH, "Organization 1",
                        now, now, null, null, AccountStatus.ACCEPTED, null,
                        new Storage(null, 100, 0, true, true, 4),
                        new OrganizationPreferences(null, null, false, false, 0, null), null,
                        new ArrayList<>(List.of(volunteer, otherVolunteer))));
                em.persist(new Organization(otherOrganizationId, "o2@example.org", DonationTestSession.HASH, "Organization 2",
                        now, now, null, null, AccountStatus.ACCEPTED, null,
                        new Storage(null, 100, 0, true, true, 4),
                        new OrganizationPreferences(null, null, false, false, 0, null), null, new ArrayList<>()));
                em.persist(new Restaurant(restaurantId, "r1@example.org", DonationTestSession.HASH, "Restaurant 1",
                        now, now, null, null, AccountStatus.ACCEPTED, new Location(32.8, 35, null, "Cafe"), null));
                return null;
            });

            var dispatcher = new RequestDispatcher(new MenuController(database),
                    new DonationController(clock, () -> database), new IncidentController(), new SettingsController(),
                    new AdminController(), new AuthenticationController(database));

            try (var server = new FoodRescueServer("localhost", 0, dispatcher, Duration.ofHours(1))) {
                server.listen();
                int port = server.getPort();
                try (var restaurantSocket = new FoodRescueClient("localhost", port);
                     var organizationSocket = new FoodRescueClient("localhost", port);
                     var otherOrganizationSocket = new FoodRescueClient("localhost", port);
                     var volunteerSocket = new FoodRescueClient("localhost", port);
                     var otherVolunteerSocket = new FoodRescueClient("localhost", port)) {
                for (var socket : List.of(restaurantSocket, organizationSocket, otherOrganizationSocket,
                        volunteerSocket, otherVolunteerSocket)) {
                    socket.connect();
                }

                // Everyone logs in and joins the notification list, like ClientApp does after login
                var r1 = user(restaurantSocket, "r1@example.org", restaurantId, SubscriberRole.RESTAURANT);
                var o1 = user(organizationSocket, "o1@example.org", organizationId, SubscriberRole.ORGANIZATION);
                var o2 = user(otherOrganizationSocket, "o2@example.org", otherOrganizationId, SubscriberRole.ORGANIZATION);
                var v1 = user(volunteerSocket, "v1@example.org", volunteerId, SubscriberRole.VOLUNTEER);
                var v2 = user(otherVolunteerSocket, "v2@example.org", otherVolunteerId, SubscriberRole.VOLUNTEER);

                // The restaurant creates a dish and publishes two donations
                var dish = new MenuItemData(null, "Soup", "Lunch", true, true, List.of(), List.of("Peas"));
                Response added = restaurantSocket.send(new Request(RequestType.ADD_MENU_ITEM,
                        new AuthenticatedPayload(r1.session(), dish))).get(5, TimeUnit.SECONDS);
                assertTrue(added.isSuccess(), added.getError());
                var menuItem = r1.api().menu(restaurantId).get(5, TimeUnit.SECONDS).getFirst();
                var draft = new CreateDonationRequest(restaurantId,
                        List.of(new CreateDonationRequest.Selection(menuItem.menuItemId(), 2, 0.5)), null,
                        AssignmentMode.OPEN_VOLUNTEER, null, now, now.plusHours(1), now.plusHours(2),
                        Duration.ofMinutes(30), StorageRequirement.AMBIENT, "Sealed", "Fresh", "Box", "Covered",
                        false, false);
                UUID openDonation = r1.api().create(draft).get(5, TimeUnit.SECONDS).donationId();

                // 1. Public: a new donation reaches every organization, and nobody else
                expect(o1, NotificationType.NEW_DONATION, true);
                expect(o2, NotificationType.NEW_DONATION, true);
                nothing(r1, v1, v2);

                UUID directDonation = r1.api().create(draft).get(5, TimeUnit.SECONDS).donationId();
                expect(o1, NotificationType.NEW_DONATION, true);
                expect(o2, NotificationType.NEW_DONATION, true);

                // 2. O1 reserves with open assignment:
                //    private to the restaurant + public task offer to every volunteer
                assertEquals(PENDING_ASSIGNMENT, ok(o1.api().requestOpenReservation(openDonation)));
                expect(r1, NotificationType.DONATION_ACCEPTED, false);
                expect(v1, NotificationType.VOLUNTEER_TASK_OFFERED, true);
                expect(v2, NotificationType.VOLUNTEER_TASK_OFFERED, true);
                nothing(o1, o2);

                // 3. V1 takes the task: private to the restaurant and O1, not to V2 or O2
                assertEquals(RESERVED, ok(v1.api().acceptOpenAssignment(openDonation)));
                expect(r1, NotificationType.DONATION_ACCEPTED, false);
                expect(o1, NotificationType.DONATION_ACCEPTED, false);
                nothing(v1, v2, o2);

                // 4. Pickup: the restaurant and O1 hear about it
                assertEquals(IN_TRANSIT, ok(v1.api().confirmDonationPickup(openDonation)));
                expect(r1, NotificationType.DONATION_PICKED_UP, false);
                expect(o1, NotificationType.DONATION_PICKED_UP, false);
                nothing(v1, v2, o2);

                // 5. Direct assignment (V1 is busy, so O1 picks V2):
                //    only the chosen volunteer is told "you were assigned"
                assertEquals(PENDING_ASSIGNMENT, ok(o1.api().requestDirectReservation(directDonation)));
                expect(r1, NotificationType.DONATION_ACCEPTED, false);
                nothing(v1, v2, o2);
                assertEquals(RESERVED, ok(o1.api().assignDirectVolunteer(directDonation, otherVolunteerId)));
                expect(v2, NotificationType.VOLUNTEER_ASSIGNED, false);
                expect(r1, NotificationType.DONATION_ACCEPTED, false);
                nothing(v1, o2, o1);

                // 6. After logout, the user leaves the list
                assertTrue(otherOrganizationSocket.unsubscribeFromNotifications().get(5, TimeUnit.SECONDS).isSuccess());
                r1.api().create(draft).get(5, TimeUnit.SECONDS);
                expect(o1, NotificationType.NEW_DONATION, true);
                nothing(o2);
                }
            }
        }
    }

    private record User(DonationClient api, UUID session, BlockingQueue<NotificationMessage> inbox) { }

    private static User user(FoodRescueClient socket, String email, UUID id, SubscriberRole role) throws Exception {
        BlockingQueue<NotificationMessage> inbox = new LinkedBlockingQueue<>();
        socket.addNotificationListener(inbox::add);
        UUID session = DonationTestSession.login(socket, email);
        Response subscribed = socket.subscribeToNotifications(id, role).get(5, TimeUnit.SECONDS);
        assertTrue(subscribed.isSuccess(), subscribed.getError());
        return new User(new DonationClient(socket, session), session, inbox);
    }

    private static Object ok(java.util.concurrent.CompletableFuture<Response> pending) throws Exception {
        Response response = pending.get(5, TimeUnit.SECONDS);
        assertTrue(response.isSuccess(), response.getError());
        return response.getPayload();
    }

    private static void expect(User user, NotificationType type, boolean broadcast) throws InterruptedException {
        NotificationMessage message = user.inbox().poll(WAIT.toMillis(), TimeUnit.MILLISECONDS);
        assertNotNull(message, "expected " + type);
        assertEquals(type, message.getType());
        assertEquals(broadcast, message.isBroadcast());
    }

    private static void nothing(User... users) throws InterruptedException {
        Thread.sleep(QUIET.toMillis());
        for (User user : users) {
            assertNull(user.inbox().poll(), "this user should not get a notification");
        }
    }
}
