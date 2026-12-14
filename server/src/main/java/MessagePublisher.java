import com.foodrescue.server.persistence.Notification;

import java.util.ArrayList;

public class MessagePublisher implements Publisher {
    private ArrayList<Subscriber> subscribers;
    private ArrayList<Notification> notificationHistory;

    public MessagePublisher(ArrayList<Subscriber> subscribers, ArrayList<Notification> notificationHistory) {
        this.subscribers = subscribers;
        this.notificationHistory = notificationHistory;
    }

    public ArrayList<Subscriber> getSubscribers() { return subscribers; }
    public void setSubscribers(ArrayList<Subscriber> subscribers) { this.subscribers = subscribers; }
    public ArrayList<Notification> getNotificationHistory() { return notificationHistory; }
    public void setNotificationHistory(ArrayList<Notification> notificationHistory) { this.notificationHistory = notificationHistory; }
    @Override
    public void subscribe(Subscriber subscriber) { throw new UnsupportedOperationException("Not implemented"); }
    @Override
    public void unsubscribe(Subscriber subscriber) { throw new UnsupportedOperationException("Not implemented"); }
    @Override
    public void notifySubscribers(Notification notification) { throw new UnsupportedOperationException("Not implemented"); }
}
