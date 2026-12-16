import com.foodrescue.common.*;
import com.foodrescue.common.enums.AccountStatus;
import com.foodrescue.common.enums.AssignmentMode;
import com.foodrescue.common.enums.DonationStatus;
import com.foodrescue.server.persistence.DatabaseAdapter;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.Supplier;
import java.util.UUID;

/** Server-side donation operation signatures. */
public class DonationController {
    private final Clock clock;
    private final Supplier<DatabaseAdapter> database;
    private final DonationLifecycle lifecycle = new DonationLifecycle();

    public DonationController() {
        this(Clock.systemDefaultZone());
    }

    DonationController(Clock clock) {
        this(clock, DatabaseAdapter::getInstance);
    }

    DonationController(Clock clock, Supplier<DatabaseAdapter> database) {
        this.clock = Objects.requireNonNull(clock);
        this.database = Objects.requireNonNull(database);
    }

    public Donation createDonation(Donation donation) { throw new UnsupportedOperationException(); }
    public Donation getDonation(UUID donationId) { throw new UnsupportedOperationException(); }
    public List<Donation> getDonations() { throw new UnsupportedOperationException(); }
    public Donation updateDonation(UUID donationId, Donation donation) { throw new UnsupportedOperationException(); }
    public Donation cancelDonation(UUID donationId, UUID organizationId) {
        return updateLifecycle(donationId, (donation, now) -> lifecycle.cancelReservation(donation, organizationId, now));
    }
    public Donation claimDonation(UUID donationId, UUID organizationId, AssignmentMode mode) {
        if (mode != AssignmentMode.ORGANIZATION_VOLUNTEER && mode != AssignmentMode.OPEN_VOLUNTEER) {
            throw new IllegalArgumentException("Choose direct or open volunteer assignment.");
        }
        return updateReservation(donationId, organizationId, null, mode);
    }

    public Donation requestRestaurantDelivery(UUID donationId, UUID restaurantId, UUID organizationId) {
        return updateReservation(donationId, organizationId, Objects.requireNonNull(restaurantId),
                AssignmentMode.RESTAURANT_DELIVER);
    }

    private Donation updateReservation(UUID donationId, UUID organizationId, UUID restaurantId, AssignmentMode mode) {
        return database.get().execute(entityManager -> {
            Donation donation = lockDonation(entityManager, donationId);
            if (mode == AssignmentMode.RESTAURANT_DELIVER && !restaurantId.equals(donation.getRestaurantId())) {
                throw new IllegalArgumentException("Only the donor can offer restaurant delivery.");
            }
            Organization organization = entityManager.find(Organization.class, organizationId);
            if (organization == null || organization.getAccountStatus() != AccountStatus.ACCEPTED) {
                throw new IllegalArgumentException("The receiving organization must be approved.");
            }
            lifecycle.requestReservation(donation, organization, mode, LocalDateTime.now(clock));
            return donation;
        });
    }

    public Donation acceptRestaurantDelivery(UUID donationId, UUID organizationId) {
        return updateLifecycle(donationId,
                (donation, now) -> lifecycle.acceptRestaurantDelivery(donation, organizationId, now));
    }

    public Donation publishForVolunteerDelivery(UUID donationId, UUID restaurantId) {
        return updateLifecycle(donationId,
                (donation, now) -> lifecycle.publishForVolunteerDelivery(donation, restaurantId, now));
    }

    public Donation assignVolunteer(UUID donationId, UUID organizationId, UUID volunteerId) {
        return reserveForVolunteer(donationId, Objects.requireNonNull(organizationId), volunteerId,
                AssignmentMode.ORGANIZATION_VOLUNTEER);
    }

    public Donation acceptVolunteerAssignment(UUID donationId, UUID volunteerId) {
        return reserveForVolunteer(donationId, null, volunteerId, AssignmentMode.OPEN_VOLUNTEER);
    }

    private Donation reserveForVolunteer(UUID donationId, UUID organizationId, UUID volunteerId, AssignmentMode mode) {
        return database.get().execute(entityManager -> {
            Donation donation = lockDonation(entityManager, donationId);
            if (mode == AssignmentMode.ORGANIZATION_VOLUNTEER && !organizationId.equals(donation.getOrganizationId())) {
                throw new IllegalArgumentException("Only the receiving organization can directly assign a volunteer.");
            }
            // Serialize assignments for the same volunteer even when the donations differ.
            Volunteer volunteer = entityManager.find(Volunteer.class, volunteerId, LockModeType.PESSIMISTIC_WRITE);
            LocalDateTime now = LocalDateTime.now(clock);
            if (!lifecycle.canAssignVolunteer(donation, mode, now)) {
                return donation;
            }
            if (volunteer == null || volunteer.getAccountStatus() != AccountStatus.ACCEPTED) {
                throw new IllegalArgumentException("The volunteer must be approved.");
            }
            if (mode == AssignmentMode.ORGANIZATION_VOLUNTEER
                    && donation.getOrganization().getVolunteers().stream().noneMatch(member -> volunteerId.equals(member.getId()))) {
                throw new IllegalArgumentException("Direct assignment requires an organization member.");
            }
            List<DonationStatus> activeStatuses = List.of(DonationStatus.RESERVED, DonationStatus.IN_TRANSIT,
                    DonationStatus.AWAITING_CONFIRMATION, DonationStatus.ON_HOLD, DonationStatus.BLOCKED);
            boolean activeDelivery = !entityManager.createQuery(
                            "select d.id from Donation d where d.volunteerId = :volunteer and d.status in :statuses", UUID.class)
                    .setParameter("volunteer", volunteerId)
                    .setParameter("statuses", activeStatuses)
                    .setMaxResults(1)
                    .getResultList().isEmpty();
            if (activeDelivery) {
                throw new IllegalStateException("The volunteer already has an active delivery.");
            }
            lifecycle.assignVolunteer(donation, volunteerId, now);
            return donation;
        });
    }
    public Donation confirmPickup(UUID donationId, UUID transporterId) {
        return updateLifecycle(donationId, (donation, now) -> lifecycle.confirmPickup(donation, transporterId, now));
    }
    public Donation confirmArrival(UUID donationId, UUID transporterId) {
        return updateLifecycle(donationId, (donation, now) -> lifecycle.confirmArrival(donation, transporterId, now));
    }
    public Donation confirmReceipt(UUID donationId, UUID organizationId) {
        return updateLifecycle(donationId, (donation, now) -> lifecycle.confirmReceipt(donation, organizationId, now));
    }

    public Donation refreshDeadlines(UUID donationId) {
        return updateLifecycle(donationId, lifecycle::advanceDeadlines);
    }

    public void refreshActiveDonationDeadlines() {
        List<DonationStatus> activeStatuses = List.of(
                DonationStatus.AVAILABLE,
                DonationStatus.PENDING_ASSIGNMENT,
                DonationStatus.RESERVED,
                DonationStatus.IN_TRANSIT,
                DonationStatus.ON_HOLD,
                DonationStatus.AWAITING_CONFIRMATION
        );

        List<UUID> donationIds = database.get().execute(entityManager ->
                entityManager.createQuery(
                                "select d.id from Donation d where d.status in :statuses", UUID.class)
                        .setParameter("statuses", activeStatuses)
                        .getResultList());

        for (UUID donationId : donationIds) {
            refreshDeadlines(donationId);
        }
    }

    private Donation updateLifecycle(UUID donationId, BiConsumer<Donation, LocalDateTime> action) {
        return database.get().execute(entityManager -> {
            Donation donation = lockDonation(entityManager, donationId);
            action.accept(donation, LocalDateTime.now(clock));
            return donation;
        });
    }

    private static Donation lockDonation(EntityManager entityManager, UUID donationId) {
        Donation donation = entityManager.find(Donation.class, donationId, LockModeType.PESSIMISTIC_WRITE);
        if (donation == null) {
            throw new IllegalArgumentException("Unknown donation.");
        }
        return donation;
    }
    public void reportIncident(UUID donationId, UUID reporterId, String description) { throw new UnsupportedOperationException(); }
}
