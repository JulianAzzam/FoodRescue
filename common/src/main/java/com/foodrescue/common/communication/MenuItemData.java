package com.foodrescue.common.communication;

import java.io.Serial;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * DTO (Data Transfer Object) for one menu item, sent between client and server (DEV-05).
 *
 * The MenuItem entity is mapped to the database by Hibernate and is not Serializable,
 * so it cannot travel over OCSF. This plain copy carries only the data the screen needs.
 * The id is null for a new item; the server gives it one.
 */
public final class MenuItemData implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private final UUID id;
    private final String name;
    private final String category;
    private final boolean kosher;
    private final boolean halal;
    private final ArrayList<String> allergens;
    private final ArrayList<String> ingredients;

    public MenuItemData(UUID id, String name, String category, boolean kosher, boolean halal,
                        List<String> allergens, List<String> ingredients) {
        this.id = id;
        this.name = name;
        this.category = category;
        this.kosher = kosher;
        this.halal = halal;
        this.allergens = allergens == null ? new ArrayList<>() : new ArrayList<>(allergens);
        this.ingredients = ingredients == null ? new ArrayList<>() : new ArrayList<>(ingredients);
    }

    public UUID getId() { return id; }
    public String getName() { return name; }
    public String getCategory() { return category; }
    public boolean isKosher() { return kosher; }
    public boolean isHalal() { return halal; }
    public List<String> getAllergens() { return new ArrayList<>(allergens); }
    public List<String> getIngredients() { return new ArrayList<>(ingredients); }
}
