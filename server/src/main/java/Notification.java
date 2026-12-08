import com.foodrescue.common.*;


import com.foodrescue.common.enums.DonationStatus;
import com.foodrescue.common.enums.NotificationType;

import java.util.UUID;

public class Notification {
    private UUID id;
    private User to;
    private User from;
    private String update;
    private DonationStatus stage;
    private NotificationType type;

    public Notification(UUID id, User to, User from, String update, DonationStatus stage, NotificationType type) {
        this.id = id;
        this.to = to;
        this.from = from;
        this.update = update;
        this.stage = stage;
        this.type = type;
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public User getTo() { return to; }
    public void setTo(User to) { this.to = to; }
    public User getFrom() { return from; }
    public void setFrom(User from) { this.from = from; }
    public String getUpdate() { return update; }
    public void setUpdate(String update) { this.update = update; }
    public DonationStatus getStage() { return stage; }
    public void setStage(DonationStatus stage) { this.stage = stage; }
    public NotificationType getType() { return type; }
    public void setType(NotificationType type) { this.type = type; }
}
