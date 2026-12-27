import com.foodrescue.common.*;
import com.foodrescue.common.enums.NotificationType;

import java.util.UUID;

/** Receives the notifications of one volunteer, plus open-assignment task offers. */
public class VolunteerSubscriber extends UserSubscriber {
    private Volunteer volunteer;

    public VolunteerSubscriber(Volunteer volunteer, NotificationChannel channel) {
        super(volunteer.getId(), channel);
        this.volunteer = volunteer;
    }

    /** Used when only the id is known (subscription over OCSF, before DEV-01 login exists). */
    public VolunteerSubscriber(UUID volunteerId, NotificationChannel channel) {
        super(volunteerId, channel);
    }

    public Volunteer getVolunteer() { return volunteer; }
    public void setVolunteer(Volunteer volunteer) { this.volunteer = volunteer; }

    @Override
    protected boolean acceptsBroadcast(NotificationType type) {
        // TODO(DEV-07): only suitable and available volunteers should get offers;
        // that filter needs the assignment rules (vehicle, area, one active task).
        return type == NotificationType.VOLUNTEER_TASK_OFFERED;
    }
}
