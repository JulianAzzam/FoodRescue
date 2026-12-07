import java.util.List;
import java.util.UUID;

/** Incident model is not yet defined in common. */
public class IncidentController {
    public IncidentController() { }

    public Object createIncident(UUID donationId, UUID reporterId, String description) { throw new UnsupportedOperationException(); }
    public Object getIncident(UUID incidentId) { throw new UnsupportedOperationException(); }
    public List<Object> getIncidents() { throw new UnsupportedOperationException(); }
    public void reviewIncident(UUID incidentId, UUID reviewerId, String notes) { throw new UnsupportedOperationException(); }
    public void resolveIncident(UUID incidentId, UUID reviewerId, String resolution) { throw new UnsupportedOperationException(); }
}
