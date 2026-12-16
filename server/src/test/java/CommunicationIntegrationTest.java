import com.foodrescue.client.FoodRescueClient;
import com.foodrescue.common.communication.Request;
import com.foodrescue.common.communication.RequestType;
import com.foodrescue.common.communication.Response;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.IOException;
import java.net.ServerSocket;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.*;

@Timeout(20)
class CommunicationIntegrationTest {
    private FoodRescueServer server;
    private final List<FoodRescueClient> clients = new ArrayList<>();
    private final List<Throwable> backgroundFailures = new java.util.concurrent.CopyOnWriteArrayList<>();
    private Thread.UncaughtExceptionHandler previousHandler;

    @BeforeEach
    void captureBackgroundFailures() {
        previousHandler = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, failure) -> backgroundFailures.add(failure));
    }

    @AfterEach
    void closeConnections() throws Exception {
        try {
            for (FoodRescueClient client : clients) {
                client.close();
            }
            if (server != null) {
                server.shutdown();
                await(() -> !server.isListening() && server.getNumberOfClients() == 0);
            }
            for (FoodRescueClient client : clients) {
                await(() -> !client.isConnected());
            }
            assertTrue(backgroundFailures.isEmpty(), () -> "Background failures: " + backgroundFailures);
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(previousHandler);
        }
    }

    @Test
    void sendsCorrelatedRequestAndResponse() throws Exception {
        start(new RequestDispatcher());
        FoodRescueClient client = connect();
        Request request = new Request(RequestType.PING, null);
        Response response = result(client.send(request));
        assertEquals(4, request.getRequestId().version());
        assertEquals(request.getRequestId(), response.getRequestId());
        assertTrue(response.isSuccess());
        assertEquals("PONG", response.getPayload());
    }

    @Test
    void reportsUnauthenticatedAndInvalidRequestsWithoutBreakingTheConnection() throws Exception {
        start(new RequestDispatcher());
        FoodRescueClient client = connect();
        Response unauthenticated = result(client.send(new Request(RequestType.GET_INCIDENT, UUID.randomUUID())));
        assertFalse(unauthenticated.isSuccess());
        assertEquals("Authentication required.", unauthenticated.getError());
        Response invalid = result(client.send(new Request(RequestType.GET_MENU, "invalid")));
        assertFalse(invalid.isSuccess());
        assertEquals("Invalid request payload.", invalid.getError());
        assertTrue(result(client.send(new Request(RequestType.PING, null))).isSuccess());
    }

    @Test
    void supportsSeveralConcurrentClients() throws Exception {
        start(new RequestDispatcher());
        for (int index = 0; index < 6; index++) {
            connect();
        }
        UUID sharedId = UUID.randomUUID();
        try (var executor = Executors.newFixedThreadPool(clients.size())) {
            var responses = new ArrayList<java.util.concurrent.Future<Response>>();
            for (FoodRescueClient client : clients) {
                responses.add(executor.submit(() ->
                        result(client.send(new Request(sharedId, RequestType.PING, null)))));
            }
            for (var response : responses) {
                assertEquals(sharedId, response.get(5, TimeUnit.SECONDS).getRequestId());
                assertEquals("PONG", response.get().getPayload());
            }
        }
        assertEquals(6, server.getNumberOfClients());
    }

    @Test
    void supportsConcurrentSendsFromOneClient() throws Exception {
        start(new RequestDispatcher());
        FoodRescueClient client = connect();
        try (var executor = Executors.newFixedThreadPool(6)) {
            var responses = new ArrayList<java.util.concurrent.Future<Response>>();
            var ids = new java.util.HashSet<UUID>();
            for (int index = 0; index < 30; index++) {
                Request request = new Request(RequestType.PING, null);
                ids.add(request.getRequestId());
                responses.add(executor.submit(() -> result(client.send(request))));
            }
            for (var response : responses) {
                assertTrue(ids.remove(response.get(5, TimeUnit.SECONDS).getRequestId()));
            }
            assertTrue(ids.isEmpty());
        }
    }

    @Test
    void correlatesOutOfOrderResponsesAndDoesNotBlockAnotherClient() throws Exception {
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        start(blockingDispatcher(entered, release));
        FoodRescueClient first = connect();
        FoodRescueClient second = connect();
        Request slow = new Request(RequestType.PING, "slow");
        var pending = first.send(slow);
        assertTrue(entered.await(5, TimeUnit.SECONDS));
        try {
            Request fast = new Request(RequestType.PING, "fast");
            assertEquals(fast.getRequestId(), result(first.send(fast)).getRequestId());
            assertTrue(result(second.send(new Request(RequestType.PING, "fast"))).isSuccess());
            assertFalse(pending.isDone());
        } finally {
            release.countDown();
        }
        assertEquals(slow.getRequestId(), result(pending).getRequestId());
    }

    @Test
    void rejectsDuplicatePendingIds() throws Exception {
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        start(blockingDispatcher(entered, release));
        FoodRescueClient client = connect();
        Request request = new Request(RequestType.PING, "slow");
        var first = client.send(request);
        assertTrue(entered.await(5, TimeUnit.SECONDS));
        try {
            ExecutionException failure = assertThrows(ExecutionException.class, () -> result(client.send(request)));
            assertInstanceOf(IllegalArgumentException.class, failure.getCause());
        } finally {
            release.countDown();
        }
        assertTrue(result(first).isSuccess());
    }

    @Test
    void timesOutAndIgnoresLateResponses() throws Exception {
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        start(blockingDispatcher(entered, release));
        FoodRescueClient client = connect();
        var pending = client.send(new Request(RequestType.PING, "slow"), Duration.ofMillis(100));
        assertTrue(entered.await(5, TimeUnit.SECONDS));
        try {
            ExecutionException failure = assertThrows(ExecutionException.class, () -> result(pending));
            assertInstanceOf(TimeoutException.class, failure.getCause());
        } finally {
            release.countDown();
        }
        assertTrue(result(client.send(new Request(RequestType.PING, "fast"))).isSuccess());
    }

    @Test
    void clientDisconnectionFailsPendingRequestsAndLeavesOtherClientsConnected() throws Exception {
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        start(blockingDispatcher(entered, release));
        FoodRescueClient first = connect();
        FoodRescueClient second = connect();
        var pending = first.send(new Request(RequestType.PING, "slow"));
        assertTrue(entered.await(5, TimeUnit.SECONDS));
        try {
            first.close();
            assertInstanceOf(IOException.class,
                    assertThrows(ExecutionException.class, () -> result(pending)).getCause());
            await(() -> server.getNumberOfClients() == 1);
            assertTrue(result(second.send(new Request(RequestType.PING, "fast"))).isSuccess());
        } finally {
            release.countDown();
        }
    }

    @Test
    void unexpectedServerDisconnectFailsPendingRequests() throws Exception {
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        start(blockingDispatcher(entered, release));
        FoodRescueClient client = connect();
        var pending = client.send(new Request(RequestType.PING, "slow"));
        assertTrue(entered.await(5, TimeUnit.SECONDS));
        try {
            for (Thread connection : server.getClientConnections()) {
                if (connection instanceof ocsf.server.ConnectionToClient peer) {
                    peer.close();
                }
            }
            assertThrows(ExecutionException.class, () -> result(pending));
            await(() -> !client.isConnected());
        } finally {
            release.countDown();
        }
    }

    @Test
    void gracefulCloseDrainsAcceptedRequestsAndDisconnectsClients() throws Exception {
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        start(blockingDispatcher(entered, release));
        FoodRescueClient client = connect();
        var pending = client.send(new Request(RequestType.PING, "slow"));
        assertTrue(entered.await(5, TimeUnit.SECONDS));
        try (var executor = Executors.newSingleThreadExecutor()) {
            var shutdown = executor.submit(() -> {
                server.close();
                return null;
            });
            try {
                assertThrows(TimeoutException.class, () -> shutdown.get(100, TimeUnit.MILLISECONDS));
            } finally {
                release.countDown();
            }
            assertTrue(result(pending).isSuccess());
            shutdown.get(5, TimeUnit.SECONDS);
        }
        await(() -> !client.isConnected());
        assertThrows(IOException.class, server::listen);
        server.close();
    }

    @Test
    void reportsConnectionFailureAndSendingWithoutAConnection() throws Exception {
        try (ServerSocket reserved = new ServerSocket(0)) {
            FoodRescueClient client = new FoodRescueClient("127.0.0.1", reserved.getLocalPort());
            assertInstanceOf(IOException.class, assertThrows(ExecutionException.class,
                    () -> result(client.send(new Request(RequestType.PING, null)))).getCause());
            client.close();
        }
        int unusedPort;
        try (ServerSocket reserved = new ServerSocket(0)) {
            unusedPort = reserved.getLocalPort();
        }
        FoodRescueClient unavailable = new FoodRescueClient("127.0.0.1", unusedPort);
        clients.add(unavailable);
        assertThrows(IOException.class, unavailable::connect);
    }

    @Test
    void rejectsUnexpectedMessagesAndKeepsTheServerAvailable() throws Exception {
        start(new RequestDispatcher());
        FoodRescueClient invalid = connect();
        invalid.sendToServer("not a Request");
        await(() -> !invalid.isConnected());
        assertTrue(result(connect().send(new Request(RequestType.PING, null))).isSuccess());
    }

    @Test
    void rejectsInvalidStreamHeadersWithoutStoppingTheListener() throws Exception {
        start(new RequestDispatcher());
        try (var peer = new java.net.Socket("127.0.0.1", server.getPort())) {
            peer.setSoTimeout(5000);
            peer.getOutputStream().write(new byte[]{1, 2, 3, 4});
            peer.getOutputStream().flush();
            assertEquals(-1, peer.getInputStream().read());
        }
        assertTrue(result(connect().send(new Request(RequestType.PING, null))).isSuccess());
    }

    @Test
    void timesOutWhenAServerDoesNotCompleteTheHandshake() throws Exception {
        try (ServerSocket silentServer = new ServerSocket(0)) {
            FoodRescueClient client = new FoodRescueClient("127.0.0.1", silentServer.getLocalPort());
            clients.add(client);
            assertInstanceOf(java.net.SocketTimeoutException.class,
                    assertThrows(IOException.class, client::connect));
        }
    }

    @Test
    void hidesControllerExceptionsAndKeepsTheConnectionUsable() throws Exception {
        start(new RequestDispatcher() {
            @Override
            public Response dispatch(Request request) {
                if (request.getType() == RequestType.GET_USERS) {
                    throw new IllegalStateException("Sensitive internal details");
                }
                return super.dispatch(request);
            }
        });
        FoodRescueClient client = connect();
        Response failure = result(client.send(new Request(RequestType.GET_USERS, null)));
        assertEquals("Request could not be completed.", failure.getError());
        assertTrue(result(client.send(new Request(RequestType.PING, null))).isSuccess());
    }

    @Test
    void productionDispatcherRejectsActorIdsAndProtectedPayloads() throws Exception {
        start(new RequestDispatcher());
        FoodRescueClient client = connect();
        UUID claimedAdmin = UUID.randomUUID();
        for (Request request : List.of(new Request(RequestType.GET_FOOD_SAFETY_REPORTS, claimedAdmin),
                new Request(RequestType.GET_REPLACEMENT_OFFERS, null),
                new Request(RequestType.CONFIRM_HANDOVER, UUID.randomUUID()),
                new Request(RequestType.BLOCK_DONATION,
                        new com.foodrescue.common.communication.IncidentMessages.Explanation(claimedAdmin, "hold")))) {
            Response response = result(client.send(request));
            assertEquals(request.getRequestId(), response.getRequestId());
            assertFalse(response.isSuccess());
            assertEquals("Authentication required.", response.getError());
            assertNull(response.getPayload());
        }
        assertTrue(result(client.send(new Request(RequestType.PING, null))).isSuccess());
    }

    private void start(RequestDispatcher dispatcher) throws IOException {
        server = new FoodRescueServer("127.0.0.1", 0, dispatcher);
        server.listen();
        assertTrue(server.getPort() > 0);
    }

    private FoodRescueClient connect() throws IOException {
        FoodRescueClient client = new FoodRescueClient("127.0.0.1", server.getPort());
        clients.add(client);
        client.connect();
        return client;
    }

    private static Response result(CompletableFuture<Response> response) throws Exception {
        return response.get(5, TimeUnit.SECONDS);
    }

    private static RequestDispatcher blockingDispatcher(CountDownLatch entered, CountDownLatch release) {
        return new RequestDispatcher() {
            @Override
            public Response dispatch(Request request) {
                if ("slow".equals(request.getPayload())) {
                    entered.countDown();
                    try {
                        if (!release.await(8, TimeUnit.SECONDS)) {
                            throw new IllegalStateException("Test request timed out");
                        }
                    } catch (InterruptedException failure) {
                        Thread.currentThread().interrupt();
                        throw new IllegalStateException(failure);
                    }
                }
                return Response.success(request.getRequestId(), "PONG");
            }
        };
    }

    private static void await(BooleanSupplier condition) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!condition.getAsBoolean() && System.nanoTime() < deadline) {
            Thread.sleep(10);
        }
        assertTrue(condition.getAsBoolean(), "Connection lifecycle did not settle");
    }
}
