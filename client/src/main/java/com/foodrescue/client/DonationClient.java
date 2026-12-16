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

    public CompletableFuture<DeliveryWorkspace> workspace() {
        return send(RequestType.GET_DELIVERY_WORKSPACE, null).thenApply(DeliveryWorkspace.class::cast);
    }

    public CompletableFuture<Response> requestDirectReservation(UUID donationId) {
        return action(RequestType.REQUEST_DIRECT_RESERVATION, donationId);
    }

    public CompletableFuture<Response> cancelDonationReservation(UUID donationId) {
        return action(RequestType.CANCEL_DONATION_RESERVATION, donationId);
    }

    public CompletableFuture<Response> requestOpenReservation(UUID donationId) {
        return action(RequestType.REQUEST_OPEN_RESERVATION, donationId);
    }

    public CompletableFuture<Response> acceptOpenAssignment(UUID donationId) {
        return action(RequestType.ACCEPT_OPEN_ASSIGNMENT, donationId);
    }

    public CompletableFuture<Response> confirmDonationPickup(UUID donationId) {
        return action(RequestType.CONFIRM_DONATION_PICKUP, donationId);
    }

    public CompletableFuture<Response> confirmDonationArrival(UUID donationId) {
        return action(RequestType.CONFIRM_DONATION_ARRIVAL, donationId);
    }

    public CompletableFuture<Response> confirmDonationReceipt(UUID donationId) {
        return action(RequestType.CONFIRM_DONATION_RECEIPT, donationId);
    }

    public CompletableFuture<Response> offerRestaurantDelivery(UUID donationId, UUID organizationId) {
        return action(RequestType.OFFER_RESTAURANT_DELIVERY,
                new RestaurantDeliveryOffer(donationId, organizationId));
    }

    public CompletableFuture<Response> acceptRestaurantDelivery(UUID donationId) {
        return action(RequestType.ACCEPT_RESTAURANT_DELIVERY, donationId);
    }

    public CompletableFuture<Response> publishForVolunteerDelivery(UUID donationId) {
        return action(RequestType.PUBLISH_FOR_VOLUNTEER_DELIVERY, donationId);
    }

    public CompletableFuture<Response> assignDirectVolunteer(UUID donationId, UUID volunteerId) {
        return action(RequestType.ASSIGN_DIRECT_VOLUNTEER,
                new DirectVolunteerAssignment(donationId, volunteerId));
    }

    private CompletableFuture<Response> action(RequestType type, Serializable data) {
        return connection.send(new Request(type, new AuthenticatedPayload(sessionId, data)));
    }

    private <T> CompletableFuture<List<T>> list(RequestType type, Serializable payload, Class<T> element) {
        return send(type, payload).thenApply(value -> {
            if (!(value instanceof List<?> rows)) throw new IllegalStateException("Expected a list");
            return rows.stream().map(element::cast).toList();
        });
    }

    private CompletableFuture<Serializable> send(RequestType type, Serializable payload) {
        return action(type, payload).thenApply(response -> {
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
