package com.foodrescue.common;

import jakarta.persistence.*;

import com.foodrescue.common.enums.AccountStatus;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.time.LocalDateTime;
import java.time.Duration;

@Entity
@Table(name = "volunteers")
@DiscriminatorValue("VOLUNTEER")
public class Volunteer extends User {
    protected Volunteer() { }

    @Embedded
    private Location location;
    @OneToOne(fetch = FetchType.LAZY, cascade = {CascadeType.PERSIST, CascadeType.MERGE})
    @JoinColumn(name = "vehicle_id", unique = true)
    private Vehicle vehicle;

    public Volunteer(UUID id, String email, String passwordHash, String name, LocalDateTime createdAt, LocalDateTime updatedAt, String phoneNumber, Address address, AccountStatus accountStatus, Location location, Vehicle vehicle) {
        super(id, email, passwordHash, name, createdAt, updatedAt, phoneNumber, address, accountStatus);
        this.location = location;
        this.vehicle = vehicle;
    }

    public Location getLocation() { return location; }
    public void setLocation(Location location) { this.location = location; }
    public Vehicle getVehicle() { return vehicle; }
    public void setVehicle(Vehicle vehicle) { this.vehicle = vehicle; }
    public void claimDonation(Donation donation) { throw new UnsupportedOperationException("Not implemented"); }
    public void updateDonation(Donation donation) { throw new UnsupportedOperationException("Not implemented"); }
    public void reportIncident(Donation donation, String description) { throw new UnsupportedOperationException("Not implemented"); }
}
