import com.foodrescue.common.*;
import com.foodrescue.common.enums.NotificationType;

import java.util.UUID;

/** Receives the notifications of one organization, plus new donations published to everyone. */
public class OrganizationSubscriber extends UserSubscriber {
    private Organization organization;

    public OrganizationSubscriber(Organization organization, NotificationChannel channel) {
        super(organization.getId(), channel);
        this.organization = organization;
    }

    /** Used when only the id is known (subscription over OCSF, before DEV-01 login exists). */
    public OrganizationSubscriber(UUID organizationId, NotificationChannel channel) {
        super(organizationId, channel);
    }

    public Organization getOrganization() { return organization; }
    public void setOrganization(Organization organization) { this.organization = organization; }

    @Override
    protected boolean acceptsBroadcast(NotificationType type) {
        return type == NotificationType.NEW_DONATION;
    }
}
