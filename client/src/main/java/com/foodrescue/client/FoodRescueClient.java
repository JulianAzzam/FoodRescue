package com.foodrescue.client;

import com.foodrescue.common.communication.DirectVolunteerAssignment;
import com.foodrescue.common.communication.Request;
import com.foodrescue.common.communication.RequestType;
import com.foodrescue.common.communication.Response;
import com.foodrescue.common.communication.RestaurantDeliveryOffer;
import ocsf.client.AbstractClient;

import java.io.IOException;
import java.time.Duration;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.TimeUnit;

public class FoodRescueClient extends AbstractClient implements AutoCloseable {
    private final Object sendLock = new Object();
    private final ConcurrentMap<UUID, CompletableFuture<Response>> pending = new ConcurrentHashMap<>();
    private boolean started;
    private boolean closed;

    public FoodRescueClient() {
        this(System.getenv().getOrDefault("SERVER_HOST", "localhost"),
                Integer.parseInt(System.getenv().getOrDefault("SERVER_PORT", "3000")));
    }

    public FoodRescueClient(String host, int port) {
        super(Objects.requireNonNull(host, "host"), port);
        if (host.isBlank() || port < 1 || port > 65535) {
            throw new IllegalArgumentException("Specify a host and a port between 1 and 65535.");
        }
    }

    public void connect() throws IOException {
        synchronized (sendLock) {
            if (closed) {
                throw new IOException("Create a new client after disconnection.");
            }
            if (!started) {
                openConnection();
                started = true;
            }
        }
    }

    public CompletableFuture<Response> send(Request request) {
        return send(request, Duration.ofSeconds(10));
    }

    public CompletableFuture<Response> requestDirectReservation(UUID donationId) {
        return send(new Request(RequestType.REQUEST_DIRECT_RESERVATION, donationId));
    }

    public CompletableFuture<Response> cancelDonationReservation(UUID donationId) {
        return send(new Request(RequestType.CANCEL_DONATION_RESERVATION, donationId));
    }

    public CompletableFuture<Response> requestOpenReservation(UUID donationId) {
        return send(new Request(RequestType.REQUEST_OPEN_RESERVATION, donationId));
    }

    public CompletableFuture<Response> acceptOpenAssignment(UUID donationId) {
        return send(new Request(RequestType.ACCEPT_OPEN_ASSIGNMENT, donationId));
    }

    public CompletableFuture<Response> confirmDonationPickup(UUID donationId) {
        return send(new Request(RequestType.CONFIRM_DONATION_PICKUP, donationId));
    }

    public CompletableFuture<Response> confirmDonationArrival(UUID donationId) {
        return send(new Request(RequestType.CONFIRM_DONATION_ARRIVAL, donationId));
    }

    public CompletableFuture<Response> confirmDonationReceipt(UUID donationId) {
        return send(new Request(RequestType.CONFIRM_DONATION_RECEIPT, donationId));
    }

    public CompletableFuture<Response> offerRestaurantDelivery(UUID donationId, UUID organizationId) {
        return send(new Request(RequestType.OFFER_RESTAURANT_DELIVERY,
                new RestaurantDeliveryOffer(donationId, organizationId)));
    }

    public CompletableFuture<Response> acceptRestaurantDelivery(UUID donationId) {
        return send(new Request(RequestType.ACCEPT_RESTAURANT_DELIVERY, donationId));
    }

    public CompletableFuture<Response> publishForVolunteerDelivery(UUID donationId) {
        return send(new Request(RequestType.PUBLISH_FOR_VOLUNTEER_DELIVERY, donationId));
    }

    public CompletableFuture<Response> assignDirectVolunteer(UUID donationId, UUID volunteerId) {
        return send(new Request(RequestType.ASSIGN_DIRECT_VOLUNTEER,
                new DirectVolunteerAssignment(donationId, volunteerId)));
    }

    public CompletableFuture<Response> send(Request request, Duration timeout) {
        Objects.requireNonNull(request, "request");
        Objects.requireNonNull(timeout, "timeout");
        long timeoutMillis = timeout.toMillis();
        if (timeoutMillis < 1) {
            throw new IllegalArgumentException("Timeout must be at least one millisecond.");
        }
        CompletableFuture<Response> response = new CompletableFuture<>();
        synchronized (sendLock) {
            if (closed || !isConnected()) {
                return CompletableFuture.failedFuture(new IOException("Client is not connected."));
            }
            if (pending.putIfAbsent(request.getRequestId(), response) != null) {
                return CompletableFuture.failedFuture(new IllegalArgumentException("Request UUID is already pending."));
            }
            response.orTimeout(timeoutMillis, TimeUnit.MILLISECONDS)
                    .whenComplete((result, failure) -> pending.remove(request.getRequestId(), response));
            try {
                sendToServer(request);
            } catch (IOException failure) {
                failPending(failure);
                try {
                    closeConnection();
                } catch (IOException cleanupFailure) {
                    failure.addSuppressed(cleanupFailure);
                }
            }
        }
        return response;
    }

    @Override
    protected void handleMessageFromServer(Object message) {
        if (!(message instanceof Response response) || response.getRequestId() == null) {
            throw new IllegalArgumentException("Unexpected server message.");
        }
        CompletableFuture<Response> request = pending.remove(response.getRequestId());
        if (request != null) {
            request.complete(response);
        }
    }

    @Override
    protected void connectionClosed() {
        failPending(new IOException("Connection closed."));
    }

    @Override
    protected void connectionException(Exception failure) {
        failPending(failure);
    }

    private void failPending(Exception failure) {
        synchronized (sendLock) {
            closed = true;
            pending.values().forEach(request -> request.completeExceptionally(failure));
            pending.clear();
        }
    }

    @Override
    public void close() throws IOException {
        synchronized (sendLock) {
            if (!closed) {
                closed = true;
                try {
                    closeConnection();
                } finally {
                    failPending(new IOException("Connection closed."));
                }
            }
        }
    }
}
