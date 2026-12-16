package com.foodrescue.common;

import jakarta.persistence.*;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.time.LocalDateTime;
import java.time.Duration;

@Embeddable
public class Location {
    protected Location() { }

    private Double latitude;
    private Double longitude;
    @Embedded
    private Address address;
    private String label;

    public Location(double latitude, double longitude, Address address, String label) {
        this.latitude = latitude;
        this.longitude = longitude;
        this.address = address;
        this.label = label;
    }

    public static Location addressOnly(Address address, String label) {
        Location result = new Location();
        result.address = address;
        result.label = label;
        return result;
    }

    public double getLatitude() { return latitude == null ? Double.NaN : latitude; }
    public void setLatitude(double latitude) { this.latitude = latitude; }
    public double getLongitude() { return longitude == null ? Double.NaN : longitude; }
    public void setLongitude(double longitude) { this.longitude = longitude; }
    public Address getAddress() { return address; }
    public void setAddress(Address address) { this.address = address; }
    public String getLabel() { return label; }
    public void setLabel(String label) { this.label = label; }
    /** Great-circle distance in kilometres using the haversine formula. */
    public double distanceTo(Location other) {
        if (other == null || !hasValidCoordinates() || !other.hasValidCoordinates()) {
            throw new IllegalArgumentException("Both locations need valid coordinates");
        }
        double lat = Math.sin(Math.toRadians(other.latitude - latitude) / 2);
        double lon = Math.sin(Math.toRadians(other.longitude - longitude) / 2);
        double a = lat * lat + Math.cos(Math.toRadians(latitude))
                * Math.cos(Math.toRadians(other.latitude)) * lon * lon;
        return 2 * 6371.0088 * Math.asin(Math.sqrt(Math.min(1, a)));
    }

    /** DEV-06 accepts a restaurant address or landmark without GPS coordinates. */
    public boolean hasPickupPoint() {
        return hasValidCoordinates() || (label != null && !label.isBlank())
                || (address != null && address.getStreet() != null && !address.getStreet().isBlank());
    }

    public boolean hasValidCoordinates() {
        return latitude != null && longitude != null && Math.abs(latitude) <= 90 && Math.abs(longitude) <= 180;
    }
}
