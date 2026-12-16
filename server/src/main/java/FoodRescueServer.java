import com.foodrescue.common.communication.Request;
import com.foodrescue.common.communication.LoginResponse;
import com.foodrescue.common.communication.RequestType;
import com.foodrescue.common.enums.NotificationType;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import com.foodrescue.common.communication.Response;
import ocsf.server.AbstractServer;
import ocsf.server.ConnectionToClient;
import com.foodrescue.server.persistence.DatabaseAdapter;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

public class FoodRescueServer extends AbstractServer implements AutoCloseable {
    private static final System.Logger LOGGER = System.getLogger(FoodRescueServer.class.getName());
    private final ScheduledExecutorService deadlineScheduler = Executors.newSingleThreadScheduledExecutor();
    private final long deadlineCheckMillis = TimeUnit.SECONDS.toMillis(30);
    private ScheduledFuture<?> deadlineCheck;
    private final String host;
    private final RequestDispatcher dispatcher;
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
        super(port);
        this.host = Objects.requireNonNull(host, "host");
        this.dispatcher = Objects.requireNonNull(dispatcher, "dispatcher");
        if (host.isBlank() || port < 0 || port > 65535) {
            throw new IllegalArgumentException("Specify a bind host and a port between 0 and 65535.");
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
            dispatcher.refreshDeadlines();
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
                    response = dispatcher.dispatch(request);
                    if (response.isSuccess() && request.getType() == RequestType.LOGIN
                            && response.getPayload() instanceof LoginResponse login) {
                        subscribe(client, login);
                    } else if (response.isSuccess() && request.getType() == RequestType.LOGOUT) {
                        unsubscribe(client);
                    }
                } catch (RuntimeException failure) {
                    response = Response.failure(request.getRequestId(), "Request could not be completed.");
                }
                send(client, response);
            });
        } catch (RejectedExecutionException failure) {
            send(client, Response.failure(request.getRequestId(), "Server is shutting down."));
        }
    }

    // Subscribe only from the server-created login result. Clients cannot select a recipient.
    private synchronized void subscribe(ConnectionToClient client, LoginResponse login) {
        unsubscribe(client);
        if (client.getInetAddress() == null) return;
        dispatcher.publisher().subscribe(new UserSubscriber(login.getUserId(), new ConnectionChannel(client)) {
            @Override protected boolean acceptsBroadcast(NotificationType type) { return false; }

            @Override public boolean isInterestedIn(com.foodrescue.server.persistence.Notification event) {
                return dispatcher.activeSession(login.getSessionId()) && super.isInterestedIn(event);
            }
        });
    }

    private synchronized void unsubscribe(ConnectionToClient client) {
        dispatcher.publisher().unsubscribeIf(subscriber -> subscriber instanceof UserSubscriber user
                && user.getChannel() instanceof ConnectionChannel channel && channel.getClient() == client);
    }

    @Override
    protected synchronized void clientDisconnected(ConnectionToClient client) {
        unsubscribe(client);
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
        deadlineScheduler.shutdownNow();
        workers.shutdown();
        try {
            if (!workers.awaitTermination(5, TimeUnit.SECONDS)) {
                workers.shutdownNow();
            }
        } catch (InterruptedException failure) {
            workers.shutdownNow();
            Thread.currentThread().interrupt();
        } finally {
            super.close();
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
