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
    /** Weight of one unit, in kilograms. */
    private double weightKg;
    private String category;
    @Column(name = "source_menu_item_id", columnDefinition = "binary(16)")
    private UUID sourceMenuItemId;

    public UUID getSourceMenuItemId() { return sourceMenuItemId; }

    /** Only the selection and amounts are inputs to publication. */
    public static DonationItem selection(UUID menuItemId, int quantity, double unitWeightKg) {
        DonationItem item = new DonationItem();
        item.sourceMenuItemId = menuItemId;
        item.setQuantity(quantity);
        item.setWeightKg(unitWeightKg);
        return item;
    }

    /** Capture the menu details so later menu edits do not change published food. */
    public static DonationItem fromMenuItem(MenuItem source, int quantity, double unitWeightKg) {
        DonationItem item = new DonationItem(UUID.randomUUID(), source.getName(), source.isKosher(),
                source.isHalal(), source.getAllergens(), source.getIngredients(), quantity, unitWeightKg);
        item.category = source.getCategory();
        item.sourceMenuItemId = source.getId();
        return item;
    }

    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }

    public DonationItem(UUID id, String name, boolean kosher, boolean halal, List<String> allergens, List<String> ingredients, int quantity, double weightKg) {
        super(id, name, kosher, halal, allergens, ingredients);
        setQuantity(quantity);
        setWeightKg(weightKg);
    }

    public int getQuantity() { return quantity; }
    public void setQuantity(int quantity) {
        if (quantity <= 0) throw new IllegalArgumentException("Quantity must be positive");
        this.quantity = quantity;
    }
    public double getWeightKg() { return weightKg; }
    public void setWeightKg(double weightKg) {
        if (!Double.isFinite(weightKg) || weightKg <= 0) {
            throw new IllegalArgumentException("Unit weight must be finite and positive");
        }
        this.weightKg = weightKg;
    }
}
