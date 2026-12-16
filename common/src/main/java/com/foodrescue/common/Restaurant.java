package com.foodrescue.common;

import jakarta.persistence.*;

import com.foodrescue.common.enums.AccountStatus;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.time.LocalDateTime;
import java.time.Duration;

@Entity
@Table(name = "restaurants")
@DiscriminatorValue("RESTAURANT")
public class Restaurant extends User {
    protected Restaurant() { }

    @Embedded
    private Location location;
    @OneToOne(fetch = FetchType.LAZY, cascade = {CascadeType.PERSIST, CascadeType.MERGE})
    @JoinColumn(name = "menu_id", unique = true)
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
