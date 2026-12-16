import com.foodrescue.common.communication.NotificationMessage;
import ocsf.server.ConnectionToClient;

import java.io.IOException;
import java.util.Objects;

/** Sends notifications to one connected client through OCSF. */
public class ConnectionChannel implements NotificationChannel {
    private final ConnectionToClient client;

    public ConnectionChannel(ConnectionToClient client) {
        this.client = Objects.requireNonNull(client, "client");
    }

    public ConnectionToClient getClient() { return client; }

    @Override
    public boolean deliver(NotificationMessage message) {
        try {
            // Same lock FoodRescueServer uses when it answers requests,
            // so a notification and a response never get mixed on the wire.
            synchronized (client) {
                client.sendToClient(message);
            }
            return true;
        } catch (IOException failure) {
            return false;
        }
    }
}
