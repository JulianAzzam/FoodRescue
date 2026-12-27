import com.foodrescue.common.communication.NotificationSubscription;
import com.foodrescue.common.communication.Request;
import com.foodrescue.common.communication.RequestType;
import com.foodrescue.common.communication.Response;
import ocsf.server.AbstractServer;
import ocsf.server.ConnectionToClient;
import com.foodrescue.server.persistence.DatabaseAdapter;
import com.foodrescue.server.persistence.ServerConfiguration;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

public class FoodRescueServer extends AbstractServer implements AutoCloseable {
    private static final System.Logger LOGGER = System.getLogger(FoodRescueServer.class.getName());
    private static final Duration DEADLINE_CHECK_INTERVAL = Duration.ofSeconds(30);
    private final String host;
    private final RequestDispatcher dispatcher;
    private final long deadlineCheckMillis;
    private final ScheduledExecutorService deadlineScheduler = Executors.newSingleThreadScheduledExecutor();
    private ScheduledFuture<?> deadlineCheck;
    private final MessagePublisher publisher;
    private final ExecutorService workers = Executors.newFixedThreadPool(
            Math.max(2, Runtime.getRuntime().availableProcessors()));
    private final AtomicBoolean shuttingDown = new AtomicBoolean();

    public FoodRescueServer() {
        this(ServerConfiguration.getOrDefault("SERVER_HOST", "localhost"),
                Integer.parseInt(ServerConfiguration.getOrDefault("SERVER_PORT", "3000")),
                new RequestDispatcher());
    }

    public FoodRescueServer(String host, int port) {
        this(host, port, new RequestDispatcher());
    }

    public FoodRescueServer(String host, int port, RequestDispatcher dispatcher) {
        this(host, port, dispatcher, new MessagePublisher(), DEADLINE_CHECK_INTERVAL);
    }

    /** DEV-08: a server whose notifications go through the given publisher (tests listen to it). */
    public FoodRescueServer(String host, int port, RequestDispatcher dispatcher, MessagePublisher publisher) {
        this(host, port, dispatcher, publisher, DEADLINE_CHECK_INTERVAL);
    }

    FoodRescueServer(String host, int port, RequestDispatcher dispatcher, Duration deadlineCheckInterval) {
        this(host, port, dispatcher, new MessagePublisher(), deadlineCheckInterval);
    }

    FoodRescueServer(String host, int port, RequestDispatcher dispatcher, MessagePublisher publisher,
                     Duration deadlineCheckInterval) {
        super(port);
        this.host = Objects.requireNonNull(host, "host");
        this.dispatcher = Objects.requireNonNull(dispatcher, "dispatcher");
        this.publisher = Objects.requireNonNull(publisher, "publisher");
        this.deadlineCheckMillis = deadlineCheckInterval.toMillis();
        // DEV-07 + DEV-08: donation status changes are announced through this server's publisher
        dispatcher.connectNotifications(new DonationEventNotifier(this.publisher));
        if (host.isBlank() || port < 0 || port > 65535) {
            throw new IllegalArgumentException("Specify a bind host and a port between 0 and 65535.");
        }
        if (deadlineCheckMillis < 1) {
            throw new IllegalArgumentException("Deadline check interval must be at least one millisecond.");
        }
    }

    @Override
    protected synchronized void serverStarted() {
        if (!shuttingDown.get()) {
            deadlineCheck = deadlineScheduler.scheduleWithFixedDelay(this::refreshDonationDeadlines,
                    deadlineCheckMillis, deadlineCheckMillis, TimeUnit.MILLISECONDS);
        }
    }

    @Override
    protected synchronized void serverStopped() {
        if (deadlineCheck != null) {
            deadlineCheck.cancel(false);
            deadlineCheck = null;
        }
    }

    private void refreshDonationDeadlines() {
        try {
            dispatcher.refreshDonationDeadlines();
        } catch (RuntimeException failure) {
            LOGGER.log(System.Logger.Level.WARNING, "Could not refresh donation deadlines.", failure);
        }
    }

    @Override
    protected ServerSocket createServerSocket(int port, int backlog) throws IOException {
        if (shuttingDown.get()) {
            throw new IOException("Server is shut down.");
        }
        ServerSocket socket = new ServerSocket(port, backlog, InetAddress.getByName(host));
        setPort(socket.getLocalPort());
        return socket;
    }

    @Override
    protected void handleMessageFromClient(Object message, ConnectionToClient client) {
        if (!(message instanceof Request request) || request.getRequestId() == null) {
            disconnect(client);
            return;
        }
        if (shuttingDown.get()) {
            send(client, Response.failure(request.getRequestId(), "Server is shutting down."));
            return;
        }
        if (request.getType() == RequestType.SUBSCRIBE_NOTIFICATIONS
                || request.getType() == RequestType.UNSUBSCRIBE_NOTIFICATIONS) {
            send(client, handleSubscription(request, client));
            return;
        }
        try {
            workers.execute(() -> {
                Response response;
                try {
                    response = dispatcher.dispatch(request);
                } catch (RuntimeException failure) {
                    response = Response.failure(request.getRequestId(), "Request could not be completed.");
                }
                send(client, response);
            });
        } catch (RejectedExecutionException failure) {
            send(client, Response.failure(request.getRequestId(), "Server is shutting down."));
        }
    }

    /** The publisher that controllers use to notify connected users (DEV-08). */
    public MessagePublisher getPublisher() {
        return publisher;
    }

    /**
     * Subscriptions are handled here, not in RequestDispatcher, because the subscriber
     * needs this client's connection to push notifications back to it.
     */
    private Response handleSubscription(Request request, ConnectionToClient client) {
        if (request.getType() == RequestType.UNSUBSCRIBE_NOTIFICATIONS) {
            if (request.getPayload() != null) {
                return Response.failure(request.getRequestId(), "Invalid request payload.");
            }
            removeSubscribers(client);
            return Response.success(request.getRequestId(), null);
        }
        if (!(request.getPayload() instanceof NotificationSubscription subscription)) {
            return Response.failure(request.getRequestId(), "Invalid request payload.");
        }
        // TODO(DEV-01): take the user from the logged-in session instead of the payload.
        NotificationChannel channel = new ConnectionChannel(client);
        UserSubscriber subscriber = switch (subscription.getRole()) {
            case RESTAURANT -> new RestaurantSubscriber(subscription.getUserId(), channel);
            case ORGANIZATION -> new OrganizationSubscriber(subscription.getUserId(), channel);
            case VOLUNTEER -> new VolunteerSubscriber(subscription.getUserId(), channel);
        };
        removeSubscribers(client); // one subscription per connection: a new one replaces the old
        publisher.subscribe(subscriber);
        return Response.success(request.getRequestId(), null);
    }

    private void removeSubscribers(ConnectionToClient client) {
        publisher.unsubscribeIf(subscriber -> subscriber instanceof UserSubscriber user
                && user.getChannel() instanceof ConnectionChannel connection
                && connection.getClient() == client);
    }

    @Override
    protected synchronized void clientDisconnected(ConnectionToClient client) {
        removeSubscribers(client);
    }

    private void send(ConnectionToClient client, Response response) {
        try {
            synchronized (client) {
                client.sendToClient(response);
            }
        } catch (IOException failure) {
            disconnect(client);
        }
    }

    private void disconnect(ConnectionToClient client) {
        try {
            client.close();
        } catch (IOException failure) {
            LOGGER.log(System.Logger.Level.WARNING, "Could not close a client connection.");
        }
    }

    @Override
    protected synchronized void clientException(ConnectionToClient client, Throwable failure) {
        removeSubscribers(client);
        disconnect(client);
    }

    @Override
    protected void listeningException(Throwable failure) {
        LOGGER.log(System.Logger.Level.ERROR, "Server listener failed.");
        try {
            shutdown();
        } catch (IOException cleanupFailure) {
            LOGGER.log(System.Logger.Level.ERROR, "Could not close the server listener.");
        }
    }

    public void shutdown() throws IOException {
        if (!shuttingDown.compareAndSet(false, true)) {
            return;
        }
        stopListening();
        synchronized (this) {
            deadlineScheduler.shutdown();
        }
        workers.shutdown();
        try {
            if (!workers.awaitTermination(5, TimeUnit.SECONDS)) {
                workers.shutdownNow();
            }
        } catch (InterruptedException failure) {
            workers.shutdownNow();
            Thread.currentThread().interrupt();
        } finally {
            try {
                if (!deadlineScheduler.awaitTermination(5, TimeUnit.SECONDS)) {
                    deadlineScheduler.shutdownNow();
                }
            } catch (InterruptedException failure) {
                deadlineScheduler.shutdownNow();
                Thread.currentThread().interrupt();
            } finally {
                super.close();
            }
        }
    }

    @Override
    public void close() throws IOException {
        shutdown();
    }

    @Override
    protected void serverClosed() {
        shuttingDown.set(true);
        deadlineScheduler.shutdownNow();
        workers.shutdownNow();
    }

    public static void main(String[] args) throws IOException {
        LOGGER.log(System.Logger.Level.INFO, "Initializing database...");

        DatabaseAdapter.getInstance();

        LOGGER.log(System.Logger.Level.INFO, "Database initialized successfully.");

        FoodRescueServer server = new FoodRescueServer();

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            try {
                server.shutdown();
            } catch (IOException failure) {
                LOGGER.log(System.Logger.Level.ERROR, "Server shutdown failed.");
            }
        }, "foodrescue-server-shutdown"));

        try {
            server.listen();
            System.out.println("FoodRescue server listening on "
                    + server.host + ":" + server.getPort());
        } catch (IOException failure) {
            try {
                server.shutdown();
            } catch (IOException cleanupFailure) {
                failure.addSuppressed(cleanupFailure);
            }
            throw failure;
        }
    }
}
