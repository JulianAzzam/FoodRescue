package com.foodrescue.client.map;

import com.foodrescue.common.Location;

/** A detected device position: the existing FoodRescue Location plus its accuracy radius in metres. */
public record LocationFix(Location location, double accuracyMeters) {
    public LocationFix {
        if (location == null || !location.hasValidCoordinates()) {
            throw new IllegalArgumentException("A location fix needs valid coordinates");
        }
        if (!Double.isFinite(accuracyMeters) || accuracyMeters < 0) accuracyMeters = 0;
    }

    public double latitude() { return location.getLatitude(); }
    public double longitude() { return location.getLongitude(); }
}
