package com.foodrescue.common;

import java.util.ArrayList;
import java.util.UUID;
import java.time.LocalDateTime;
import java.time.Duration;

public class DonationItem extends FoodItem {
    private int quantity;
    private double weightKg;

    public DonationItem(UUID id, String name, boolean kosher, boolean halal, ArrayList<String> allergens, ArrayList<String> ingredients, int quantity, double weightKg) {
        super(id, name, kosher, halal, allergens, ingredients);
        this.quantity = quantity;
        this.weightKg = weightKg;
    }

    public int getQuantity() { return quantity; }
    public void setQuantity(int quantity) { this.quantity = quantity; }
    public double getWeightKg() { return weightKg; }
    public void setWeightKg(double weightKg) { this.weightKg = weightKg; }
}
