package com.foodrescue.common;

import com.foodrescue.common.enums.AccountStatus;

import java.util.ArrayList;
import java.util.UUID;
import java.time.LocalDateTime;
import java.time.Duration;

public class Organization extends User {
    private Location location;
    private Storage storage;
    private OrganizationPreferences preferences;
    private String code; // Code used by volunteers to join an Organization
    private ArrayList<Volunteer> volunteers;

    public Organization(UUID id, String email, String passwordHash, String name, LocalDateTime createdAt, LocalDateTime updatedAt, String phoneNumber, Address address, AccountStatus accountStatus, Location location, Storage storage, OrganizationPreferences preferences, String code, ArrayList<Volunteer> volunteers) {
        super(id, email, passwordHash, name, createdAt, updatedAt, phoneNumber, address, accountStatus);
        this.location = location;
        this.storage = storage;
        this.preferences = preferences;
        this.code = code;
        this.volunteers = volunteers;
    }

    public Location getLocation() { return location; }
    public void setLocation(Location location) { this.location = location; }
    public Storage getStorage() { return storage; }
    public void setStorage(Storage storage) { this.storage = storage; }
    public OrganizationPreferences getPreferences() { return preferences; }
    public void setPreferences(OrganizationPreferences preferences) { this.preferences = preferences; }
    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
    public ArrayList<Volunteer> getVolunteers() { return volunteers; }
    public void setVolunteers(ArrayList<Volunteer> volunteers) { this.volunteers = volunteers; }
    public void claimDonation(Donation donation) { throw new UnsupportedOperationException("Not implemented"); }
    public void updateDonation(Donation donation) { throw new UnsupportedOperationException("Not implemented"); }
    public void updatePreferences(OrganizationPreferences preferences) { throw new UnsupportedOperationException("Not implemented"); }
    public void updateStorage(Storage storage) { throw new UnsupportedOperationException("Not implemented"); }
}
