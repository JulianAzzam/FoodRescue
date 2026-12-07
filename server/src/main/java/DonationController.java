import com.foodrescue.common.*;
import java.util.List;
import java.util.UUID;

/** Server-side donation operation signatures. */
public class DonationController {
    public DonationController() { }

    public Donation createDonation(Donation donation) { throw new UnsupportedOperationException(); }
    public Donation getDonation(UUID donationId) { throw new UnsupportedOperationException(); }
    public List<Donation> getDonations() { throw new UnsupportedOperationException(); }
    public Donation updateDonation(UUID donationId, Donation donation) { throw new UnsupportedOperationException(); }
    public void cancelDonation(UUID donationId) { throw new UnsupportedOperationException(); }
    public Donation claimDonation(UUID donationId, UUID organizationId) { throw new UnsupportedOperationException(); }
    public Donation assignVolunteer(UUID donationId, UUID volunteerId) { throw new UnsupportedOperationException(); }
    public Donation confirmPickup(UUID donationId, UUID volunteerId) { throw new UnsupportedOperationException(); }
    public Donation confirmArrival(UUID donationId, UUID volunteerId) { throw new UnsupportedOperationException(); }
    public Donation confirmReceipt(UUID donationId, UUID organizationId) { throw new UnsupportedOperationException(); }
    public void reportIncident(UUID donationId, UUID reporterId, String description) { throw new UnsupportedOperationException(); }
}
