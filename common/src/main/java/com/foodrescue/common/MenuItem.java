package com.foodrescue.common;

import jakarta.persistence.*;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.time.LocalDateTime;
import java.time.Duration;

@Entity
@Table(name = "menu_items")
public class MenuItem extends FoodItem {
    protected MenuItem() { }

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "menu_id", nullable = false)
    private Menu menu;

    public Menu getMenu() { return menu; }
    public void setMenu(Menu menu) {
        if (this.menu == menu) {
            return;
        }
        Menu previous = this.menu;
        this.menu = menu;
        if (previous != null) {
            previous.removeItem(this);
        }
        if (menu != null) {
            menu.addItem(this);
        }
    }

    private String category;

    public MenuItem(UUID id, String name, boolean kosher, boolean halal, List<String> allergens, List<String> ingredients, String category) {
        super(id, name, kosher, halal, allergens, ingredients);
        this.category = category;
    }

    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }
}
