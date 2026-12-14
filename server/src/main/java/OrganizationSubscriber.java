import com.foodrescue.common.*;
import com.foodrescue.server.persistence.Notification;

public class OrganizationSubscriber implements Subscriber {
    private Organization organization;

    public OrganizationSubscriber(Organization organization) {
        this.organization = organization;
    }

    public Organization getOrganization() { return organization; }
    public void setOrganization(Organization organization) { this.organization = organization; }
    @Override
    public void update(Notification notification) { throw new UnsupportedOperationException("Not implemented"); }
}
