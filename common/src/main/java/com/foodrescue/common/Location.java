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

    private double latitude;
    private double longitude;
    @Embedded
    private Address address;
    private String label;

    public Location(double latitude, double longitude, Address address, String label) {
        this.latitude = latitude;
        this.longitude = longitude;
        this.address = address;
        this.label = label;
    }

    public double getLatitude() { return latitude; }
    public void setLatitude(double latitude) { this.latitude = latitude; }
    public double getLongitude() { return longitude; }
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

    private boolean hasValidCoordinates() {
        return Math.abs(latitude) <= 90 && Math.abs(longitude) <= 180;
    }
}
