import com.foodrescue.common.Donation;
import com.foodrescue.common.Organization;
import com.foodrescue.common.enums.AccountStatus;
import com.foodrescue.common.enums.DonationStatus;
import com.foodrescue.common.enums.AssignmentMode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static com.foodrescue.common.enums.DonationStatus.*;
import static org.junit.jupiter.api.Assertions.*;

class DonationLifecycleTest {
    private static final LocalDateTime NOON = LocalDateTime.of(2026, 12, 15, 12, 0);
    private final UUID restaurant = UUID.randomUUID();
    private final UUID organization = UUID.randomUUID();
    private final UUID volunteer = UUID.randomUUID();
    private final DonationLifecycle lifecycle = new DonationLifecycle();

    @ParameterizedTest
    @EnumSource(value = AssignmentMode.class, names = {"ORGANIZATION_VOLUNTEER", "OPEN_VOLUNTEER"})
    void firstReservationAndFirstVolunteerAssignmentWin(AssignmentMode mode) {
        Donation donation = available();
        lifecycle.requestReservation(donation, receivingOrganization(organization), mode, NOON);
        assertEquals(PENDING_ASSIGNMENT, donation.getStatus());
        assertThrows(IllegalStateException.class, () -> lifecycle.requestReservation(
                donation, receivingOrganization(UUID.randomUUID()), mode, NOON.plusSeconds(1)));
        assertEquals(organization, donation.getOrganizationId());
        assertTrue(lifecycle.canAssignVolunteer(donation, mode, NOON.plusMinutes(8)));
        lifecycle.assignVolunteer(donation, volunteer, NOON.plusMinutes(8));
        assertEquals(RESERVED, donation.getStatus());
        assertEquals(volunteer, donation.getVolunteerId());
        assertThrows(IllegalStateException.class,
                () -> lifecycle.canAssignVolunteer(donation, mode, NOON.plusMinutes(8)));
    }

    @Test
    void temporaryReservationIsReleasedAfterTheGracePeriod() {
        Donation donation = available();
        lifecycle.requestReservation(donation, receivingOrganization(organization),
                AssignmentMode.ORGANIZATION_VOLUNTEER, NOON);
        assertFalse(lifecycle.advanceDeadlines(donation, NOON.plusMinutes(8)));
        assertFalse(lifecycle.canAssignVolunteer(donation, AssignmentMode.ORGANIZATION_VOLUNTEER,
                NOON.plusMinutes(9)));
        assertEquals(AVAILABLE, donation.getStatus());
        assertNull(donation.getOrganizationId());
        assertNull(donation.getAssignmentRequestedAt());
    }

    @Test
    void restaurantDeliveryRequiresAcceptanceFromTheSelectedOrganization() {
        Donation donation = available();
        lifecycle.requestReservation(donation, receivingOrganization(organization), AssignmentMode.RESTAURANT_DELIVER, NOON);
        assertThrows(IllegalArgumentException.class,
                () -> lifecycle.acceptRestaurantDelivery(donation, UUID.randomUUID(), NOON.plusMinutes(1)));
        lifecycle.acceptRestaurantDelivery(donation, organization, NOON.plusMinutes(7));
        assertEquals(RESERVED, donation.getStatus());
        assertNull(donation.getVolunteerId());
    }

    @Test
    void restaurantDeliveryOfferExpiresAfterEightMinutes() {
        Donation donation = available();
        lifecycle.requestReservation(donation, receivingOrganization(organization), AssignmentMode.RESTAURANT_DELIVER, NOON);
        lifecycle.acceptRestaurantDelivery(donation, organization, NOON.plusMinutes(8));
        assertEquals(AVAILABLE, donation.getStatus());
        assertNull(donation.getOrganizationId());
        assertThrows(IllegalStateException.class, () -> lifecycle.requestReservation(donation,
                receivingOrganization(organization), AssignmentMode.OPEN_VOLUNTEER, NOON.plusMinutes(9)));
        lifecycle.publishForVolunteerDelivery(donation, restaurant, NOON.plusMinutes(9));
        lifecycle.requestReservation(donation, receivingOrganization(organization),
                AssignmentMode.OPEN_VOLUNTEER, NOON.plusMinutes(9));
        assertEquals(PENDING_ASSIGNMENT, donation.getStatus());
    }

    private Donation available() {
        Donation donation = reserved(null);
        donation.setLatestPickupAt(NOON.plusMinutes(30));
        donation.setOrganizationId(null);
        donation.setVolunteerId(null);
        donation.setStatus(AVAILABLE);
        return donation;
    }

    private Organization receivingOrganization(UUID id) {
        return new Organization(id, "organization@example.org", "hash", "Organization",
                NOON, NOON, null, null, AccountStatus.ACCEPTED, null, null, null, null, List.of());
    }

    @ParameterizedTest
    @EnumSource(value = DonationStatus.class, names = {"PENDING_ASSIGNMENT", "RESERVED"})
    void releasesAValidReservationAndClearsTheAssignment(DonationStatus status) {
        Donation donation = reserved(AssignmentMode.ORGANIZATION_VOLUNTEER);
        donation.setStatus(status);
        donation.setAssignmentRequestedAt(NOON.minusMinutes(2));

        lifecycle.cancelReservation(donation, organization, donation.getLatestPickupAt());

        assertEquals(AVAILABLE, donation.getStatus());
        assertNull(donation.getOrganizationId());
        assertNull(donation.getVolunteerId());
        assertNull(donation.getAssignmentMode());
        assertNull(donation.getAssignmentRequestedAt());
    }

    @Test
    void cancellationAfterThePickupDeadlineLeavesTheDonationExpired() {
        Donation donation = reserved(AssignmentMode.OPEN_VOLUNTEER);
        lifecycle.cancelReservation(donation, organization, donation.getLatestPickupAt().plusSeconds(1));
        assertEquals(EXPIRED, donation.getStatus());
        assertNull(donation.getOrganizationId());
        assertNull(donation.getVolunteerId());
    }

    @Test
    void cancellationRequiresTheReceivingOrganizationAndIsRejectedAfterDeparture() {
        Donation donation = reserved(AssignmentMode.RESTAURANT_DELIVER);
        assertThrows(IllegalArgumentException.class,
                () -> lifecycle.cancelReservation(donation, restaurant, NOON));
        assertEquals(RESERVED, donation.getStatus());
        lifecycle.confirmPickup(donation, restaurant, NOON);
        assertThrows(IllegalStateException.class,
                () -> lifecycle.cancelReservation(donation, organization, NOON.plusMinutes(1)));
        assertEquals(IN_TRANSIT, donation.getStatus());
        assertEquals(organization, donation.getOrganizationId());
    }

    @ParameterizedTest
    @EnumSource(AssignmentMode.class)
    void deliversAfterBothConfirmationsWithinTheOriginalDeliveryWindow(AssignmentMode mode) {
        Donation donation = reserved(mode);
        UUID transporter = mode == AssignmentMode.RESTAURANT_DELIVER ? restaurant : volunteer;

        lifecycle.confirmPickup(donation, transporter, NOON);
        assertEquals(IN_TRANSIT, donation.getStatus());
        assertEquals(NOON, donation.getOriginalPickupAt());

        lifecycle.confirmArrival(donation, transporter, NOON.plusMinutes(20));
        assertEquals(AWAITING_CONFIRMATION, donation.getStatus());
        assertEquals(NOON.plusMinutes(20), donation.getTransporterConfirmedAt());

        lifecycle.confirmReceipt(donation, organization, NOON.plusMinutes(30));
        assertEquals(DELIVERED, donation.getStatus());
        assertEquals(NOON.plusMinutes(30), donation.getOrganizationConfirmedAt());
    }

    @Test
    void acceptsOrganizationConfirmationBeforeTransporterConfirmation() {
        Donation donation = reserved(AssignmentMode.OPEN_VOLUNTEER);
        lifecycle.confirmPickup(donation, volunteer, NOON);
        lifecycle.confirmReceipt(donation, organization, NOON.plusMinutes(10));
        assertEquals(AWAITING_CONFIRMATION, donation.getStatus());
        lifecycle.confirmArrival(donation, volunteer, NOON.plusMinutes(11));
        assertEquals(DELIVERED, donation.getStatus());
    }

    @Test
    void rejectsWrongTransporterAndBlockedPickupWithoutStartingTheClock() {
        Donation donation = reserved(AssignmentMode.OPEN_VOLUNTEER);
        assertThrows(IllegalArgumentException.class,
                () -> lifecycle.confirmPickup(donation, restaurant, NOON));
        assertEquals(RESERVED, donation.getStatus());
        donation.setStatus(BLOCKED);
        assertThrows(IllegalStateException.class,
                () -> lifecycle.confirmPickup(donation, volunteer, NOON));
        assertEquals(BLOCKED, donation.getStatus());
        assertNull(donation.getOriginalPickupAt());
    }

    @Test
    void expiresDonationWhenPickupIsAttemptedAfterThePickupDeadline() {
        Donation donation = reserved(AssignmentMode.OPEN_VOLUNTEER);
        lifecycle.confirmPickup(donation, volunteer, donation.getLatestPickupAt().plusSeconds(1));
        assertEquals(EXPIRED, donation.getStatus());
        assertNull(donation.getOriginalPickupAt());
    }

    @Test
    void rejectsConfirmationBeforePickupAndReceiptFromAnotherOrganization() {
        Donation donation = reserved(AssignmentMode.OPEN_VOLUNTEER);
        assertThrows(IllegalStateException.class,
                () -> lifecycle.confirmArrival(donation, volunteer, NOON));
        lifecycle.confirmPickup(donation, volunteer, NOON);
        assertThrows(IllegalArgumentException.class,
                () -> lifecycle.confirmReceipt(donation, UUID.randomUUID(), NOON.plusMinutes(1)));
        assertEquals(IN_TRANSIT, donation.getStatus());
        assertNull(donation.getOrganizationConfirmedAt());
    }

    @Test
    void originalDeliveryDeadlineTakesPrecedenceOverRemainingConfirmationTime() {
        Donation donation = reserved(AssignmentMode.OPEN_VOLUNTEER);
        lifecycle.confirmPickup(donation, volunteer, NOON);
        lifecycle.confirmArrival(donation, volunteer, NOON.plusMinutes(25));
        assertFalse(lifecycle.advanceDeadlines(donation, NOON.plusMinutes(30)));
        lifecycle.confirmReceipt(donation, organization, NOON.plusMinutes(30).plusSeconds(1));
        assertEquals(INCOMPLETE, donation.getStatus());
        assertEquals(NOON.plusMinutes(25), donation.getTransporterConfirmedAt());
        assertNull(donation.getOrganizationConfirmedAt());
    }

    @Test
    void duplicateConfirmationDoesNotExtendTheConfirmationWindow() {
        Donation donation = reserved(AssignmentMode.OPEN_VOLUNTEER);
        lifecycle.confirmPickup(donation, volunteer, NOON);
        lifecycle.confirmArrival(donation, volunteer, NOON.plusMinutes(5));
        lifecycle.confirmArrival(donation, volunteer, NOON.plusMinutes(10));
        assertEquals(NOON.plusMinutes(5), donation.getTransporterConfirmedAt());
        assertTrue(lifecycle.advanceDeadlines(donation, NOON.plusMinutes(20)));
        assertEquals(INCOMPLETE, donation.getStatus());
    }

    @Test
    void timeOnHoldCountsAgainstTheOriginalDeliveryWindow() {
        Donation donation = reserved(AssignmentMode.OPEN_VOLUNTEER);
        lifecycle.confirmPickup(donation, volunteer, NOON);
        donation.setStatus(ON_HOLD);
        assertTrue(lifecycle.advanceDeadlines(donation, NOON.plusMinutes(31)));
        assertEquals(INCOMPLETE, donation.getStatus());
        assertEquals(NOON, donation.getOriginalPickupAt());
    }

    private Donation reserved(AssignmentMode mode) {
        return new Donation(UUID.randomUUID(), restaurant, organization, volunteer, List.of(),
                RESERVED, mode, null, null, null, NOON.minusHours(1), NOON.minusHours(1),
                NOON.minusMinutes(5), NOON.plusMinutes(5), Duration.ofMinutes(30),
                null, null, null, null, null);
    }
}
