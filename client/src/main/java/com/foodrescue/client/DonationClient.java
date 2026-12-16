package com.foodrescue.client;

import com.foodrescue.common.communication.*;

import java.io.Serializable;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Typed asynchronous operations on the application's existing OCSF connection. */
public final class DonationClient {
    private final FoodRescueClient connection;
    private final UUID sessionId;

    public DonationClient(FoodRescueClient connection, UUID sessionId) {
        this.connection = Objects.requireNonNull(connection);
        this.sessionId = Objects.requireNonNull(sessionId);
    }

    public CompletableFuture<List<DonationMenuItem>> menu(UUID restaurantId) {
        return list(RequestType.GET_DONATION_MENU, restaurantId, DonationMenuItem.class);
    }

    public CompletableFuture<DonationDetails> create(CreateDonationRequest draft) {
        return send(RequestType.CREATE_DONATION, draft).thenApply(DonationDetails.class::cast);
    }

    public CompletableFuture<DonationDetails> details(UUID donationId) {
        return send(RequestType.GET_DONATION, donationId).thenApply(DonationDetails.class::cast);
    }

    public CompletableFuture<List<DonationSummary>> discover(DonationSearch search) {
        return list(RequestType.GET_DONATIONS, search, DonationSummary.class);
    }

    private <T> CompletableFuture<List<T>> list(RequestType type, Serializable payload, Class<T> element) {
        return send(type, payload).thenApply(value -> {
            if (!(value instanceof List<?> rows)) throw new IllegalStateException("Expected a list");
            return rows.stream().map(element::cast).toList();
        });
    }

    private CompletableFuture<Serializable> send(RequestType type, Serializable payload) {
        return connection.send(new Request(type, new AuthenticatedPayload(sessionId, payload))).thenApply(response -> {
            if (!response.isSuccess()) throw new RequestRejectedException(response.getError());
            if (response.getPayload() == null) throw new IllegalStateException("Missing donation response");
            return response.getPayload();
        });
    }

    public static final class RequestRejectedException extends IllegalArgumentException {
        private RequestRejectedException(String message) {
            super(message);
        }
    }
}
