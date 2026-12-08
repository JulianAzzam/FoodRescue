package com.foodrescue.common;

import java.util.ArrayList;
import java.util.UUID;
import java.time.LocalDateTime;
import java.time.Duration;

public class FoodItem {
    private UUID id;
    private String name;
    private boolean kosher;
    private boolean halal;
    private ArrayList<String> allergens;
    private ArrayList<String> ingredients;

    public FoodItem(UUID id, String name, boolean kosher, boolean halal, ArrayList<String> allergens, ArrayList<String> ingredients) {
        this.id = id;
        this.name = name;
        this.kosher = kosher;
        this.halal = halal;
        this.allergens = allergens;
        this.ingredients = ingredients;
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public boolean isKosher() { return kosher; }
    public void setKosher(boolean kosher) { this.kosher = kosher; }
    public boolean isHalal() { return halal; }
    public void setHalal(boolean halal) { this.halal = halal; }
    public ArrayList<String> getAllergens() { return allergens; }
    public void setAllergens(ArrayList<String> allergens) { this.allergens = allergens; }
    public ArrayList<String> getIngredients() { return ingredients; }
    public void setIngredients(ArrayList<String> ingredients) { this.ingredients = ingredients; }
}
