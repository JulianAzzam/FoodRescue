package com.foodrescue.common;

import jakarta.persistence.*;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.time.LocalDateTime;
import java.time.Duration;

@MappedSuperclass
public class FoodItem {
    protected FoodItem() { }

    @Id
    @Column(columnDefinition = "binary(16)")
    private UUID id;
    private String name;
    private boolean kosher;
    private boolean halal;
    @ElementCollection
    @Column(name = "value")
    @OrderColumn(name = "position")
    private List<String> allergens = new ArrayList<>();
    @ElementCollection
    @Column(name = "value")
    @OrderColumn(name = "position")
    private List<String> ingredients = new ArrayList<>();

    public FoodItem(UUID id, String name, boolean kosher, boolean halal, List<String> allergens, List<String> ingredients) {
        this.id = id;
        this.name = name;
        this.kosher = kosher;
        this.halal = halal;
        this.allergens = allergens == null ? new ArrayList<>() : new ArrayList<>(allergens);
        this.ingredients = ingredients == null ? new ArrayList<>() : new ArrayList<>(ingredients);
    }

    @PrePersist
    protected void assignId() {
        if (id == null) {
            id = UUID.randomUUID();
        }
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public boolean isKosher() { return kosher; }
    public void setKosher(boolean kosher) { this.kosher = kosher; }
    public boolean isHalal() { return halal; }
    public void setHalal(boolean halal) { this.halal = halal; }
    public List<String> getAllergens() { return allergens; }
    public void setAllergens(List<String> allergens) { this.allergens = allergens == null ? new ArrayList<>() : new ArrayList<>(allergens); }
    public List<String> getIngredients() { return ingredients; }
    public void setIngredients(List<String> ingredients) { this.ingredients = ingredients == null ? new ArrayList<>() : new ArrayList<>(ingredients); }
}
