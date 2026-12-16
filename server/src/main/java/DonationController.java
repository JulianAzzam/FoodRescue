import com.foodrescue.common.*;
import com.foodrescue.server.persistence.DatabaseAdapter;
import jakarta.persistence.LockModeType;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.UUID;

/** Server-side donation operation signatures. */
public class DonationController {
    private final Clock clock;
    private final DonationLifecycle lifecycle = new DonationLifecycle();

    public DonationController() {
        this(Clock.systemDefaultZone());
    }

    DonationController(Clock clock) {
        this.clock = Objects.requireNonNull(clock);
    }

    public Donation createDonation(Donation donation) { throw new UnsupportedOperationException(); }
    public Donation getDonation(UUID donationId) { throw new UnsupportedOperationException(); }
    public List<Donation> getDonations() { throw new UnsupportedOperationException(); }
    public Donation updateDonation(UUID donationId, Donation donation) { throw new UnsupportedOperationException(); }
    public Donation cancelDonation(UUID donationId, UUID organizationId) {
        return updateLifecycle(donationId, (donation, now) -> lifecycle.cancelReservation(donation, organizationId, now));
    }
    public Donation claimDonation(UUID donationId, UUID organizationId) { throw new UnsupportedOperationException(); }
    public Donation assignVolunteer(UUID donationId, UUID volunteerId) { throw new UnsupportedOperationException(); }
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

    private Donation updateLifecycle(UUID donationId, BiConsumer<Donation, LocalDateTime> action) {
        return DatabaseAdapter.getInstance().execute(entityManager -> {
            Donation donation = entityManager.find(Donation.class, donationId, LockModeType.PESSIMISTIC_WRITE);
            if (donation == null) {
                throw new IllegalArgumentException("Unknown donation.");
            }
            action.accept(donation, LocalDateTime.now(clock));
            return donation;
        });
    }
    public void reportIncident(UUID donationId, UUID reporterId, String description) { throw new UnsupportedOperationException(); }
}
