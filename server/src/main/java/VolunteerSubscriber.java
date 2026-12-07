import com.foodrescue.common.*;
public class VolunteerSubscriber implements Subscriber {
    private Volunteer volunteer;

    public VolunteerSubscriber(Volunteer volunteer) {
        this.volunteer = volunteer;
    }

    public Volunteer getVolunteer() { return volunteer; }
    public void setVolunteer(Volunteer volunteer) { this.volunteer = volunteer; }
    @Override
    public void update(Notification notification) { throw new UnsupportedOperationException("Not implemented"); }
}
