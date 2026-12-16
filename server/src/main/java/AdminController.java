import com.foodrescue.common.*;
import com.foodrescue.common.communication.IncidentMessages.CaseList;
import com.foodrescue.common.communication.IncidentMessages.DonationChoice;
import com.foodrescue.server.persistence.DatabaseAdapter;
import com.foodrescue.server.service.FoodSafetyService;
import java.util.List;
import java.util.UUID;

public class AdminController {
    public AdminController() { }

    private FoodSafetyService safety() {
        return new FoodSafetyService(DatabaseAdapter.getInstance());
    }

    public List<DonationChoice> adminDonations(UUID adminId, CaseList filter) {
        return safety().adminDonations(adminId, filter);
    }

    public FoodSafetyService.CaseDetails inspectDonation(UUID donationId, UUID adminId) {
        return safety().inspectDonation(donationId, adminId);
    }

    public AdministrativeDecision blockByDonation(UUID donationId, UUID adminId, String reason) {
        return safety().blockByDonation(donationId, adminId, reason);
    }

    public AdministrativeDecision blockDonation(UUID incidentId, UUID adminId, String reason) {
        return safety().blockDonation(incidentId, adminId, reason);
    }

    public AdministrativeDecision unblockDonation(UUID donationId, UUID adminId, long blockId, String reason) {
        return safety().unblockDonation(donationId, adminId, blockId, reason);
    }

    public AdministrativeDecision permanentlyCloseDonation(UUID donationId, UUID adminId, long blockId, String reason) {
        return safety().permanentlyCloseDonation(donationId, adminId, blockId, reason);
    }

    public List<AdministrativeDecision> getDecisionHistory(UUID donationId, UUID adminId) {
        return safety().getDecisionHistory(donationId, adminId);
    }

    public List<User> getUsers() { throw new UnsupportedOperationException(); }
    public List<RegistrationForm> getRegistrationRequests() { throw new UnsupportedOperationException(); }
    public User approveRegistration(UUID requestId) { throw new UnsupportedOperationException(); }
    public void rejectRegistration(UUID requestId, String reason) { throw new UnsupportedOperationException(); }
    public void requestAdditionalInformation(UUID requestId, String message) { throw new UnsupportedOperationException(); }
    public List<Donation> getActiveDonations() { throw new UnsupportedOperationException(); }
}
