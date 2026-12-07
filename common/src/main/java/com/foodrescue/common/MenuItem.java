package com.foodrescue.common;

import java.util.ArrayList;
import java.util.UUID;
import java.time.LocalDateTime;
import java.time.Duration;

public class MenuItem extends FoodItem {
    private String category;

    public MenuItem(UUID id, String name, boolean kosher, boolean halal, ArrayList<String> allergens, ArrayList<String> ingredients, String category) {
        super(id, name, kosher, halal, allergens, ingredients);
        this.category = category;
    }

    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }
}
