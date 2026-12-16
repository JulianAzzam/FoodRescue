package com.foodrescue.common.communication;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

public record RestaurantDeliveryOffer(UUID donationId, UUID organizationId) implements Serializable {
    public RestaurantDeliveryOffer {
        Objects.requireNonNull(donationId);
        Objects.requireNonNull(organizationId);
    }
}
