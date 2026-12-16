import com.foodrescue.client.FoodRescueClient;
import com.foodrescue.common.communication.*;
import com.foodrescue.common.User;
import com.foodrescue.common.Donation;
import java.util.concurrent.TimeUnit;
import com.foodrescue.common.TransportHandover;
import com.foodrescue.server.persistence.DatabaseAdapter;
import com.foodrescue.server.service.TransportationIncidentService;

import java.time.LocalDateTime;
import java.util.UUID;

import static com.foodrescue.common.enums.AssignmentMode.OPEN_VOLUNTEER;
import static com.foodrescue.common.enums.DonationStatus.*;
import static org.junit.jupiter.api.Assertions.*;

/** Invoked from the packaged H2 fixture because the controllers are in the unnamed package. */
public final class ReservationScenario {
    public static void rebook(UUID id, UUID owner, UUID driver, UUID next) throws Exception {
        var db = DatabaseAdapter.getInstance();
        var donations = new DonationController();
        var incidents = new TransportationIncidentService(db);
        var controller = new IncidentController();
        controller.publisher().subscribe(notification -> {
            throw new IllegalStateException("Simulate delivery failure");
        });
        UUID first = donations.claimDonation(id, owner, OPEN_VOLUNTEER).getTransportAttemptId();
        assertNotNull(first);
        donations.acceptVolunteerAssignment(id, driver);
        var report = controller.reportTransportationIncident(id, driver, "Breakdown", null, first);
        var events = controller.publisher().getNotificationHistory();
        assertEquals(1, events.size());
        assertEquals(owner, events.getFirst().getTo().getId());
        assertEquals(com.foodrescue.common.enums.NotificationType.REPLACEMENT_NEEDED, events.getFirst().getType());
        assertTrue(events.getFirst().getUpdate().contains(report.getId().toString()));
        UUID old = db.read(Donation.class, id).getTransportAttemptId();
        assertTrue(incidents.offerReplacement(old, owner, false).contains(next));
        assertEquals("Restaurant reception", incidents.availableOffers(next).getFirst().pickup().getLabel());
        assertNull(donations.cancelDonation(id, owner).getTransportAttemptId());
        UUID fresh = donations.claimDonation(id, owner, OPEN_VOLUNTEER).getTransportAttemptId();
        assertNotNull(fresh);
        assertNotEquals(first, fresh);
        var history = incidents.transportationIncidents(id, owner);
        assertEquals(old, history.getFirst().handover().getId());
        assertEquals(fresh, history.getFirst().currentAttemptId());
        donations.acceptVolunteerAssignment(id, driver);
        assertThrows(IllegalStateException.class,
                () -> incidents.reportTransportationIncident(id, driver, "Stale", null, first));
        incidents.reportTransportationIncident(id, driver, "New interruption", null, fresh);
        assertTrue(incidents.availableOffers(next).isEmpty());
        assertThrows(IllegalStateException.class, () -> incidents.acceptReplacement(old, next));
        assertThrows(IllegalStateException.class, () -> incidents.assignReplacement(old, owner, next, true));
        assertNotNull(db.read(TransportHandover.class, old));
        UUID current = db.read(Donation.class, id).getTransportAttemptId();
        incidents.assignReplacement(current, owner, next, false);
        try (var server = new FoodRescueServer("127.0.0.1", 0)) {
            server.listen();
            assertFalse(pickup(server.getPort(), id, driver).isSuccess());
            assertEquals(IN_TRANSIT, pickup(server.getPort(), id, next).getPayload());
        }
    }

    private static Response pickup(int port, UUID donation, UUID actor) throws Exception {
        String email = DatabaseAdapter.getInstance().execute(em -> {
            User user = em.find(User.class, actor);
            user.setPasswordHash(PasswordHasher.hashPassword("Rescue123"));
            return user.getEmail();
        });
        try (var client = new FoodRescueClient("127.0.0.1", port)) {
            client.connect();
            var response = client.send(new Request(RequestType.LOGIN, new LoginRequest(email, "Rescue123")))
                    .get(5, TimeUnit.SECONDS);
            assertTrue(response.isSuccess(), response.getError());
            var login = (LoginResponse) response.getPayload();
            return client.send(new Request(RequestType.CONFIRM_DONATION_PICKUP,
                    new AuthenticatedPayload(login.getSessionId(), donation))).get(5, TimeUnit.SECONDS);
        }
    }

    public static void compete(UUID held, UUID other, UUID owner, UUID volunteer) {
        var donations = new DonationController();
        donations.claimDonation(other, owner, OPEN_VOLUNTEER);
        assertThrows(IllegalStateException.class, () -> donations.acceptVolunteerAssignment(other, volunteer));
        DatabaseAdapter.getInstance().execute(em -> {
            em.find(Donation.class, held).setExpiresAt(LocalDateTime.now().minusSeconds(1));
            return null;
        });
        donations.refreshActiveDonationDeadlines();
        assertEquals(INCOMPLETE, donations.getDonation(held).getStatus());
        assertEquals(RESERVED, donations.acceptVolunteerAssignment(other, volunteer).getStatus());
    }
}
