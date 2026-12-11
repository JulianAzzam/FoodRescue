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
    public double distanceTo(Location other) { throw new UnsupportedOperationException("Not implemented"); }
}
