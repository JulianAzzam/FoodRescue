import com.foodrescue.common.communication.Request;
import com.foodrescue.common.communication.Response;
import com.foodrescue.common.communication.RequestType;
import ocsf.server.AbstractServer;
import ocsf.server.ConnectionToClient;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.time.Duration;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

public class FoodRescueServer extends AbstractServer implements AutoCloseable {
    private static final System.Logger LOGGER = System.getLogger(FoodRescueServer.class.getName());
    private static final String AUTHENTICATED_ORGANIZATION = "authenticatedOrganizationId";
    private static final String AUTHENTICATED_TRANSPORTER = "authenticatedTransporterId";
    private static final Duration DEADLINE_CHECK_INTERVAL = Duration.ofSeconds(30);
    private final String host;
    private final RequestDispatcher dispatcher;
    private final long deadlineCheckMillis;
    private final ScheduledExecutorService deadlineScheduler = Executors.newSingleThreadScheduledExecutor();
    private ScheduledFuture<?> deadlineCheck;
    private final ExecutorService workers = Executors.newFixedThreadPool(
            Math.max(2, Runtime.getRuntime().availableProcessors()));
    private final AtomicBoolean shuttingDown = new AtomicBoolean();

    public FoodRescueServer() {
        this(System.getenv().getOrDefault("SERVER_HOST", "localhost"),
                Integer.parseInt(System.getenv().getOrDefault("SERVER_PORT", "3000")),
                new RequestDispatcher());
    }

    public FoodRescueServer(String host, int port) {
        this(host, port, new RequestDispatcher());
    }

    public FoodRescueServer(String host, int port, RequestDispatcher dispatcher) {
        this(host, port, dispatcher, DEADLINE_CHECK_INTERVAL);
    }

    FoodRescueServer(String host, int port, RequestDispatcher dispatcher, Duration deadlineCheckInterval) {
        super(port);
        this.host = Objects.requireNonNull(host, "host");
        this.dispatcher = Objects.requireNonNull(dispatcher, "dispatcher");
        this.deadlineCheckMillis = deadlineCheckInterval.toMillis();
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
        try {
            workers.execute(() -> {
                Response response;
                try {
                    UUID organizationId;
                    UUID transporterId;
                    synchronized (client) {
                        organizationId = client.getInfo(AUTHENTICATED_ORGANIZATION) instanceof UUID id ? id : null;
                        transporterId = client.getInfo(AUTHENTICATED_TRANSPORTER) instanceof UUID id ? id : null;
                    }
                    response = switch (request.getType()) {
                        case REQUEST_DIRECT_RESERVATION, ASSIGN_DIRECT_VOLUNTEER, CANCEL_DONATION_RESERVATION,
                                REQUEST_OPEN_RESERVATION, CONFIRM_DONATION_RECEIPT, ACCEPT_RESTAURANT_DELIVERY ->
                                dispatcher.dispatch(request, organizationId);
                        case ACCEPT_OPEN_ASSIGNMENT, CONFIRM_DONATION_PICKUP, CONFIRM_DONATION_ARRIVAL,
                                OFFER_RESTAURANT_DELIVERY, PUBLISH_FOR_VOLUNTEER_DELIVERY ->
                                dispatcher.dispatch(request, null, transporterId);
                        default -> dispatcher.dispatch(request);
                    };
                } catch (RuntimeException failure) {
                    response = Response.failure(request.getRequestId(), "Request could not be completed.");
                }
                send(client, response);
            });
        } catch (RejectedExecutionException failure) {
            send(client, Response.failure(request.getRequestId(), "Server is shutting down."));
        }
    }

    /** Called by the server's sign-in handler after verifying the organization account. */
    protected final void setAuthenticatedOrganization(ConnectionToClient client, UUID organizationId) {
        synchronized (client) {
            client.setInfo(AUTHENTICATED_ORGANIZATION, organizationId);
            client.setInfo(AUTHENTICATED_TRANSPORTER, null);
        }
    }

    /** Called by the server's sign-in handler after verifying the transporter account. */
    protected final void setAuthenticatedTransporter(ConnectionToClient client, UUID transporterId) {
        synchronized (client) {
            client.setInfo(AUTHENTICATED_ORGANIZATION, null);
            client.setInfo(AUTHENTICATED_TRANSPORTER, transporterId);
        }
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
            System.out.println("FoodRescue server listening on " + server.host + ":" + server.getPort());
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
