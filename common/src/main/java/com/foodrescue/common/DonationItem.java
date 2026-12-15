package com.foodrescue.common;

import jakarta.persistence.*;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.time.LocalDateTime;
import java.time.Duration;

@Entity
@Table(name = "donation_items")
public class DonationItem extends FoodItem {
    protected DonationItem() { }

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "donation_id", nullable = false)
    private Donation donation;

    public Donation getDonation() { return donation; }
    public void setDonation(Donation donation) {
        if (this.donation == donation) {
            return;
        }
        Donation previous = this.donation;
        this.donation = donation;
        if (previous != null) {
            previous.removeItem(this);
        }
        if (donation != null) {
            donation.addItem(this);
        }
    }

    private int quantity;
    private double weightKg;

    public DonationItem(UUID id, String name, boolean kosher, boolean halal, List<String> allergens, List<String> ingredients, int quantity, double weightKg) {
        super(id, name, kosher, halal, allergens, ingredients);
        this.quantity = quantity;
        this.weightKg = weightKg;
    }

    public int getQuantity() { return quantity; }
    public void setQuantity(int quantity) { this.quantity = quantity; }
    public double getWeightKg() { return weightKg; }
    public void setWeightKg(double weightKg) { this.weightKg = weightKg; }
}
