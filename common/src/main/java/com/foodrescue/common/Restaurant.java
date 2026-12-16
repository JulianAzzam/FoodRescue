package com.foodrescue.common;

import jakarta.persistence.*;

import com.foodrescue.common.enums.AccountStatus;
import com.foodrescue.common.enums.DonationStatus;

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
    /** Mark a validated, unsaved donation as available for this restaurant. */
    public void publishDonation(Donation donation) {
        if (getAccountStatus() != AccountStatus.ACCEPTED || getId() == null
                || donation == null || !getId().equals(donation.getRestaurantId())) {
            throw new IllegalArgumentException("An approved restaurant must own the donation");
        }
        if (donation.getId() != null || donation.getStatus() != null || donation.getItems().isEmpty()) {
            throw new IllegalArgumentException("Only a new, nonempty draft can be published");
        }
        LocalDateTime now = LocalDateTime.now();
        donation.setCreatedAt(now);
        donation.setUpdatedAt(now);
        donation.setStatus(DonationStatus.AVAILABLE);
    }
    public void cancelDonation(Donation donation) { throw new UnsupportedOperationException("Not implemented"); }
}
