package com.foodrescue.common.communication;

import java.io.Serializable;
import java.util.List;
import java.util.UUID;

/** A persisted restaurant menu option available to the publication form. */
public record DonationMenuItem(UUID menuItemId, String name, String category, boolean kosher, boolean halal,
                               List<String> allergens, List<String> ingredients) implements Serializable {
    public DonationMenuItem {
        allergens = List.copyOf(allergens);
        ingredients = List.copyOf(ingredients);
    }
}
