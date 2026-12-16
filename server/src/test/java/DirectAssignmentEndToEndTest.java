import com.foodrescue.client.FoodRescueClient;
import com.foodrescue.common.Donation;
import com.foodrescue.common.Organization;
import com.foodrescue.common.Restaurant;
import com.foodrescue.common.Volunteer;
import com.foodrescue.common.communication.Response;
import com.foodrescue.common.enums.AccountStatus;
import com.foodrescue.common.enums.AssignmentMode;
import com.foodrescue.server.persistence.DatabaseAdapter;
import jakarta.persistence.Persistence;
import ocsf.server.ConnectionToClient;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static com.foodrescue.common.enums.DonationStatus.*;
import static org.junit.jupiter.api.Assertions.*;

class DirectAssignmentEndToEndTest {
    @Test
    @Timeout(45)
    void organizationReservesAssignsAndCancelsThroughOcsf() throws Exception {
        Clock clock = Clock.fixed(Instant.parse("2026-12-16T10:00:00Z"), ZoneOffset.UTC);
        LocalDateTime now = LocalDateTime.now(clock);
        UUID organizationId = UUID.randomUUID();
        UUID restaurantId = UUID.randomUUID();
        UUID volunteerId = UUID.randomUUID();
        UUID outsiderId = UUID.randomUUID();
        UUID donationId = UUID.randomUUID();
        UUID openDonationId = UUID.randomUUID();
        UUID restaurantDonationId = UUID.randomUUID();
        UUID overdueDonationId = UUID.randomUUID();
        UUID lapsedReservationId = UUID.randomUUID();
        UUID overdueDeliveryId = UUID.randomUUID();
        UUID unconfirmedDeliveryId = UUID.randomUUID();
        LocalDateTime overduePickup = now.minusMinutes(31);
        LocalDateTime transporterConfirmation = now.minusMinutes(16);
        try (var database = new DatabaseAdapter(Persistence.createEntityManagerFactory("foodrescue", Map.of(
                "jakarta.persistence.jdbc.driver", "org.h2.Driver",
                "jakarta.persistence.jdbc.url", "jdbc:h2:mem:direct_assignment_" + UUID.randomUUID()
                        + ";NON_KEYWORDS=VALUE",
                "jakarta.persistence.jdbc.user", "sa",
                "jakarta.persistence.jdbc.password", "",
                "hibernate.dialect", "org.hibernate.dialect.H2Dialect",
                "hibernate.hbm2ddl.auto", "create-drop")))) {
            database.execute(em -> {
                Volunteer volunteer = new Volunteer(volunteerId, "member@example.org", null, "Member",
                        now, now, null, null, AccountStatus.ACCEPTED, null, null);
                em.persist(volunteer);
                em.persist(new Volunteer(outsiderId, "outsider@example.org", null, "Outsider",
                        now, now, null, null, AccountStatus.ACCEPTED, null, null));
                em.persist(new Organization(organizationId, "organization@example.org", null, "Organization",
                        now, now, null, null, AccountStatus.ACCEPTED, null, null, null, null,
                        new ArrayList<>(List.of(volunteer))));
                em.persist(new Restaurant(restaurantId, "restaurant@example.org", null, "Restaurant",
                        now, now, null, null, AccountStatus.ACCEPTED, null, null));
                em.persist(new Donation(donationId, restaurantId, null, null, List.of(), AVAILABLE, null,
                        null, null, null, now, now, now, now.plusHours(1), Duration.ofMinutes(30),
                        null, null, null, null, null));
                for (UUID id : List.of(openDonationId, restaurantDonationId)) {
                    em.persist(new Donation(id, restaurantId, null, null, List.of(), AVAILABLE, null,
                            null, null, null, now, now, now, now.plusHours(1), Duration.ofMinutes(30),
                            null, null, null, null, null));
                }
                em.persist(new Donation(overdueDonationId, restaurantId, null, null, List.of(), AVAILABLE, null,
                        null, null, null, now, now, now.minusHours(1), now.minusMinutes(1), Duration.ofMinutes(30),
                        null, null, null, null, null));
                em.persist(new Donation(lapsedReservationId, restaurantId, organizationId, null, List.of(),
                        PENDING_ASSIGNMENT, AssignmentMode.ORGANIZATION_VOLUNTEER, null, null, null,
                        now.minusHours(1), now.minusMinutes(10), now.minusHours(1), now.plusHours(1),
                        Duration.ofMinutes(30), null, now.minusMinutes(9), null, null, null));
                em.persist(new Donation(overdueDeliveryId, restaurantId, organizationId, volunteerId, List.of(),
                        IN_TRANSIT, AssignmentMode.ORGANIZATION_VOLUNTEER, null, null, null,
                        now.minusHours(1), overduePickup, now.minusHours(1), now.minusMinutes(20),
                        Duration.ofMinutes(30), overduePickup, now.minusMinutes(45), null, null, null));
                em.persist(new Donation(unconfirmedDeliveryId, restaurantId, organizationId, outsiderId, List.of(),
                        AWAITING_CONFIRMATION, AssignmentMode.OPEN_VOLUNTEER, null, null, null,
                        now.minusHours(1), transporterConfirmation, now.minusHours(1), now.minusMinutes(20),
                        Duration.ofHours(1), now.minusMinutes(25), now.minusMinutes(45),
                        transporterConfirmation, transporterConfirmation, null));
                return null;
            });
            CountDownLatch deadlineSweepCompleted = new CountDownLatch(1);
            var donations = new DonationController(clock, () -> database);
            var dispatcher = new RequestDispatcher(new MenuController(), donations,
                    new IncidentController(), new SettingsController(), new AdminController()) {
                @Override
                void refreshDonationDeadlines() {
                    super.refreshDonationDeadlines();
                    deadlineSweepCompleted.countDown();
                }
            };
            AtomicBoolean nextConnectionIsOrganization = new AtomicBoolean();
            AtomicReference<UUID> nextTransporter = new AtomicReference<>();
            try (var server = new FoodRescueServer("localhost", 0, dispatcher, Duration.ofMillis(100)) {
                @Override
                protected void clientConnected(ConnectionToClient client) {
                    if (nextConnectionIsOrganization.getAndSet(false)) {
                        setAuthenticatedOrganization(client, organizationId);
                    } else {
                        UUID transporterId = nextTransporter.getAndSet(null);
                        if (transporterId != null) {
                            setAuthenticatedTransporter(client, transporterId);
                        }
                    }
                }
            }) {
                server.listen();
                assertTrue(deadlineSweepCompleted.await(10, TimeUnit.SECONDS));
                assertEquals(EXPIRED, database.read(Donation.class, overdueDonationId).getStatus());
                Donation released = database.read(Donation.class, lapsedReservationId);
                assertEquals(AVAILABLE, released.getStatus());
                assertNull(released.getOrganizationId());
                assertNull(released.getAssignmentMode());
                assertNull(released.getAssignmentRequestedAt());

                Donation overdueDelivery = database.read(Donation.class, overdueDeliveryId);
                assertEquals(INCOMPLETE, overdueDelivery.getStatus());
                assertEquals(overduePickup, overdueDelivery.getOriginalPickupAt());
                assertEquals(volunteerId, overdueDelivery.getVolunteerId());

                Donation unconfirmedDelivery = database.read(Donation.class, unconfirmedDeliveryId);
                assertEquals(INCOMPLETE, unconfirmedDelivery.getStatus());
                assertEquals(transporterConfirmation, unconfirmedDelivery.getTransporterConfirmedAt());
                assertNull(unconfirmedDelivery.getOrganizationConfirmedAt());
                try (var anonymous = new FoodRescueClient("localhost", server.getPort())) {
                    anonymous.connect();
                    Response denied = anonymous.requestDirectReservation(donationId).get(5, TimeUnit.SECONDS);
                    assertFalse(denied.isSuccess());
                    assertEquals(AVAILABLE, database.read(Donation.class, donationId).getStatus());
                }
                nextConnectionIsOrganization.set(true);
                try (var organization = new FoodRescueClient("localhost", server.getPort())) {
                    organization.connect();
                    Response reservation = organization.requestDirectReservation(donationId).get(5, TimeUnit.SECONDS);
                    assertTrue(reservation.isSuccess(), reservation.getError());
                    assertEquals(PENDING_ASSIGNMENT, reservation.getPayload());
                    Response wrongVolunteer = organization.assignDirectVolunteer(donationId, outsiderId)
                            .get(5, TimeUnit.SECONDS);
                    assertFalse(wrongVolunteer.isSuccess());
                    assertEquals(PENDING_ASSIGNMENT, database.read(Donation.class, donationId).getStatus());
                    Response assignment = organization.assignDirectVolunteer(donationId, volunteerId)
                            .get(5, TimeUnit.SECONDS);
                    assertTrue(assignment.isSuccess(), assignment.getError());
                    assertEquals(RESERVED, assignment.getPayload());

                    Donation saved = database.read(Donation.class, donationId);
                    assertEquals(RESERVED, saved.getStatus());
                    assertEquals(AssignmentMode.ORGANIZATION_VOLUNTEER, saved.getAssignmentMode());
                    assertEquals(organizationId, saved.getOrganizationId());
                    assertEquals(volunteerId, saved.getVolunteerId());

                    try (var anonymous = new FoodRescueClient("localhost", server.getPort())) {
                        anonymous.connect();
                        Response denied = anonymous.cancelDonationReservation(donationId).get(5, TimeUnit.SECONDS);
                        assertFalse(denied.isSuccess());
                        assertEquals(RESERVED, database.read(Donation.class, donationId).getStatus());
                    }

                    Response cancellation = organization.cancelDonationReservation(donationId).get(5, TimeUnit.SECONDS);
                    assertTrue(cancellation.isSuccess(), cancellation.getError());
                    assertEquals(AVAILABLE, cancellation.getPayload());
                    Donation cancelled = database.read(Donation.class, donationId);
                    assertEquals(AVAILABLE, cancelled.getStatus());
                    assertNull(cancelled.getOrganizationId());
                    assertNull(cancelled.getVolunteerId());
                    assertNull(cancelled.getAssignmentMode());

                    assertEquals(PENDING_ASSIGNMENT,
                            organization.requestDirectReservation(donationId).get(5, TimeUnit.SECONDS).getPayload());
                    assertEquals(RESERVED,
                            organization.assignDirectVolunteer(donationId, volunteerId).get(5, TimeUnit.SECONDS).getPayload());
                    nextTransporter.set(volunteerId);
                    try (var volunteer = new FoodRescueClient("localhost", server.getPort())) {
                        volunteer.connect();
                        assertStatus(IN_TRANSIT, volunteer.confirmDonationPickup(donationId));
                        Response tooLate = organization.cancelDonationReservation(donationId).get(5, TimeUnit.SECONDS);
                        assertFalse(tooLate.isSuccess());
                        assertEquals(IN_TRANSIT, database.read(Donation.class, donationId).getStatus());
                        assertStatus(AWAITING_CONFIRMATION, volunteer.confirmDonationArrival(donationId));
                        assertStatus(DELIVERED, organization.confirmDonationReceipt(donationId));
                        assertEquals(DELIVERED, database.read(Donation.class, donationId).getStatus());

                        assertStatus(PENDING_ASSIGNMENT, organization.requestOpenReservation(openDonationId));
                        assertStatus(RESERVED, volunteer.acceptOpenAssignment(openDonationId));
                        assertEquals(volunteerId, database.read(Donation.class, openDonationId).getVolunteerId());
                    }
                    nextTransporter.set(restaurantId);
                    try (var restaurant = new FoodRescueClient("localhost", server.getPort())) {
                        restaurant.connect();
                        assertStatus(PENDING_ASSIGNMENT,
                                restaurant.offerRestaurantDelivery(restaurantDonationId, organizationId));
                        assertStatus(RESERVED, organization.acceptRestaurantDelivery(restaurantDonationId));
                        assertStatus(IN_TRANSIT, restaurant.confirmDonationPickup(restaurantDonationId));
                        assertStatus(AWAITING_CONFIRMATION, organization.confirmDonationReceipt(restaurantDonationId));
                        assertStatus(DELIVERED, restaurant.confirmDonationArrival(restaurantDonationId));
                        assertEquals(DELIVERED, database.read(Donation.class, restaurantDonationId).getStatus());
                    }
                }
            }
        }
    }

    private static void assertStatus(com.foodrescue.common.enums.DonationStatus expected,
                                     java.util.concurrent.CompletableFuture<Response> pending) throws Exception {
        Response response = pending.get(5, TimeUnit.SECONDS);
        assertTrue(response.isSuccess(), response.getError());
        assertEquals(expected, response.getPayload());
    }
}
