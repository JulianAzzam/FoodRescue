import com.foodrescue.common.Incident;
import com.foodrescue.common.Location;
import com.foodrescue.common.TransportHandover;
import com.foodrescue.common.enums.DonationStatus;
import com.foodrescue.common.communication.IncidentMessages.Candidate;
import com.foodrescue.common.communication.IncidentMessages.DonationChoice;
import com.foodrescue.common.communication.IncidentMessages.PendingPickup;
import com.foodrescue.server.persistence.DatabaseAdapter;
import com.foodrescue.server.service.FoodSafetyService;
import com.foodrescue.server.service.TransportationIncidentService;
import com.foodrescue.server.service.TransportationIncidentService.HandoverInfo;

import java.util.List;
import java.util.UUID;

public class IncidentController {
    public IncidentController() { }

    private FoodSafetyService safety() {
        return new FoodSafetyService(DatabaseAdapter.getInstance());
    }

    public Incident reportFoodSafetyIncident(UUID donationId, UUID reporterId, String type, String description) {
        return safety().reportFoodSafetyIncident(donationId, reporterId, type, description);
    }

    // Legacy signatures cannot supply the mandatory problem type or authenticated actor.
    public Object createIncident(UUID donationId, UUID reporterId, String description) {
        throw new IllegalArgumentException("Specify a problem type using reportFoodSafetyIncident.");
    }

    public Object getIncident(UUID incidentId) {
        throw new SecurityException("Administrator identity required.");
    }

    public List<Object> getIncidents() {
        throw new SecurityException("Administrator identity required.");
    }

    public FoodSafetyService.IncidentDetails getIncident(UUID incidentId, UUID adminId) {
        return safety().getIncident(incidentId, adminId);
    }

    public List<Incident> getIncidents(UUID adminId) {
        return safety().getIncidents(adminId);
    }

    public void reviewIncident(UUID incidentId, UUID reviewerId, String notes) {
        safety().reviewIncident(incidentId, reviewerId, notes);
    }

    public void resolveIncident(UUID incidentId, UUID reviewerId, String resolution) {
        safety().resolveIncident(incidentId, reviewerId, resolution);
    }

    private TransportationIncidentService transportation() {
        return new TransportationIncidentService(DatabaseAdapter.getInstance());
    }

    public List<TransportationIncidentService.TransportRecord> transportationIncidents(UUID donationId, UUID actor) {
        return transportation().transportationIncidents(donationId, actor);
    }

    public List<Candidate> suitableReplacements(UUID handoverId, UUID organizationId, boolean cold) {
        return transportation().suitableReplacements(handoverId, organizationId, cold);
    }

    public Incident reportDelay(UUID donationId, UUID volunteerId, String description) {
        return transportation().reportDelay(donationId, volunteerId, description);
    }

    public List<DonationChoice> myDonations(UUID actorId) {
        return safety().myDonations(actorId);
    }

    public List<PendingPickup> pendingPickups(UUID volunteerId) {
        return transportation().pendingPickups(volunteerId);
    }

    public List<TransportationIncidentService.AvailableOffer> availableOffers(UUID volunteerId) {
        return transportation().availableOffers(volunteerId);
    }

    public Incident reportTransportationIncident(UUID donationId, UUID reporterId, String description,
                                                  Location pickup, UUID expectedAttemptId) {
        return transportation().reportTransportationIncident(donationId, reporterId, description, pickup, expectedAttemptId);
    }

    public TransportHandover withdrawReplacement(UUID attemptId, UUID organizationId) {
        return transportation().withdrawReplacement(attemptId, organizationId);
    }

    public TransportHandover assignReplacement(UUID handoverId, UUID organizationId,
                                                UUID volunteerId, boolean needsColdChain) {
        return transportation().assignReplacement(handoverId, organizationId, volunteerId, needsColdChain);
    }

    public List<UUID> offerReplacement(UUID handoverId, UUID organizationId, boolean needsColdChain) {
        return transportation().offerReplacement(handoverId, organizationId, needsColdChain);
    }

    public TransportHandover acceptReplacement(UUID handoverId, UUID volunteerId) {
        return transportation().acceptReplacement(handoverId, volunteerId);
    }

    public HandoverInfo getHandoverInfo(UUID handoverId, UUID volunteerId) {
        return transportation().getHandoverInfo(handoverId, volunteerId);
    }

    public DonationStatus confirmHandover(UUID handoverId, UUID volunteerId) {
        return transportation().confirmHandover(handoverId, volunteerId);
    }
}
