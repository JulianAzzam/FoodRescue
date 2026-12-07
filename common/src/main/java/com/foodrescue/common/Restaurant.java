package com.foodrescue.common;

import com.foodrescue.common.enums.AccountStatus;

import java.util.ArrayList;
import java.util.UUID;
import java.time.LocalDateTime;
import java.time.Duration;

public class Restaurant extends User {
    private Location location;
    private Menu menu;
    private String code;

    public Restaurant(UUID id, String email, String passwordHash, String name, LocalDateTime createdAt, LocalDateTime updatedAt, String phoneNumber, Address address, AccountStatus accountStatus, Location location, Menu menu) {
        super(id, email, passwordHash, name, createdAt, updatedAt, phoneNumber, address, accountStatus);
        this.location = location;
        this.menu = menu;
    }

    public Location getLocation() { return location; }
    public void setLocation(Location location) { this.location = location; }
    public Menu getMenu() { return menu; }
    public void setMenu(Menu menu) { this.menu = menu; }
    public void publishDonation(Donation donation) { throw new UnsupportedOperationException("Not implemented"); }
    public void cancelDonation(Donation donation) { throw new UnsupportedOperationException("Not implemented"); }
}
