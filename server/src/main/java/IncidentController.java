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

import static com.foodrescue.common.enums.NotificationType.*;

public class IncidentController {
    private final MessagePublisher publisher = new MessagePublisher();
    private final DonationEventNotifier events = new DonationEventNotifier(publisher);

    MessagePublisher publisher() { return publisher; }

    private static void afterCommit(Runnable notification) {
        try {
            notification.run();
        } catch (RuntimeException failure) {
            System.getLogger(IncidentController.class.getName()).log(System.Logger.Level.WARNING,
                    "Incident committed but notification delivery failed.", failure);
        }
    }

    private FoodSafetyService safety() {
        return new FoodSafetyService(DatabaseAdapter.getInstance());
    }

    public Incident reportFoodSafetyIncident(UUID donationId, UUID reporterId, String type, String description) {
        var result = safety().reportFoodSafetyIncident(donationId, reporterId, type, description);
        afterCommit(() -> events.safety(result));
        return result;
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
        var result = transportation().reportTransport(donationId, volunteerId, description, true, null, null);
        afterCommit(() -> events.transport(result, true));
        return result.incident();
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
        var result = transportation().reportTransport(donationId, reporterId, description, false, pickup, expectedAttemptId);
        afterCommit(() -> events.transport(result, false));
        return result.incident();
    }

    public TransportHandover withdrawReplacement(UUID attemptId, UUID organizationId) {
        return transportation().withdrawReplacement(attemptId, organizationId);
    }

    public TransportHandover assignReplacement(UUID handoverId, UUID organizationId,
                                                UUID volunteerId, boolean needsColdChain) {
        var result = transportation().assignReplacement(handoverId, organizationId, volunteerId, needsColdChain);
        afterCommit(() -> events.replacement(handoverId, List.of(volunteerId), VOLUNTEER_ASSIGNED));
        return result;
    }

    public List<UUID> offerReplacement(UUID handoverId, UUID organizationId, boolean needsColdChain) {
        var result = transportation().offerReplacement(handoverId, organizationId, needsColdChain);
        afterCommit(() -> events.replacement(handoverId, result, VOLUNTEER_TASK_OFFERED));
        return result;
    }

    public TransportHandover acceptReplacement(UUID handoverId, UUID volunteerId) {
        var result = transportation().acceptReplacement(handoverId, volunteerId);
        afterCommit(() -> events.replacement(handoverId, List.of(volunteerId), VOLUNTEER_ASSIGNED));
        return result;
    }

    public HandoverInfo getHandoverInfo(UUID handoverId, UUID volunteerId) {
        return transportation().getHandoverInfo(handoverId, volunteerId);
    }

    public DonationStatus confirmHandover(UUID handoverId, UUID volunteerId) {
        return transportation().confirmHandover(handoverId, volunteerId);
    }
}
