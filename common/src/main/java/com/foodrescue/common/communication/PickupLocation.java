package com.foodrescue.common.communication;

import java.io.Serializable;

public record PickupLocation(double latitude, double longitude, String label, String street,
                             String city, String stateOrRegion, String postalCode, String country)
        implements Serializable {
    public static PickupLocation addressOnly(String label) {
        return new PickupLocation(Double.NaN, Double.NaN, label, null, null, null, null, null);
    }

    public boolean hasCoordinates() {
        return Math.abs(latitude) <= 90 && Math.abs(longitude) <= 180;
    }
}
