import com.foodrescue.common.communication.Request;
import com.foodrescue.common.communication.Response;
import com.foodrescue.common.communication.RequestType;
import ocsf.server.AbstractServer;
import ocsf.server.ConnectionToClient;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

public class FoodRescueServer extends AbstractServer implements AutoCloseable {
    private static final System.Logger LOGGER = System.getLogger(FoodRescueServer.class.getName());
    private static final String AUTHENTICATED_ORGANIZATION = "authenticatedOrganizationId";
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
                    synchronized (client) {
                        organizationId = client.getInfo(AUTHENTICATED_ORGANIZATION) instanceof UUID id ? id : null;
                    }
                    response = request.getType() == RequestType.REQUEST_DIRECT_RESERVATION
                            || request.getType() == RequestType.ASSIGN_DIRECT_VOLUNTEER
                            ? dispatcher.dispatch(request, organizationId) : dispatcher.dispatch(request);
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
