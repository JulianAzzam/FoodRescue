package com.foodrescue.common;

import jakarta.persistence.*;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.time.LocalDateTime;
import java.time.Duration;

@Entity
@Table(name = "menus")
public class Menu {
    protected Menu() { }

    @Id
    @Column(columnDefinition = "binary(16)")
    private UUID id = UUID.randomUUID();

    public UUID getId() { return id; }

    @OneToMany(mappedBy = "menu", cascade = {CascadeType.PERSIST, CascadeType.MERGE})
    private List<MenuItem> items = new ArrayList<>();
    private boolean kosher;
    private boolean halal;

    public Menu(List<MenuItem> items, boolean kosher, boolean halal) {
        setItems(items);
        this.kosher = kosher;
        this.halal = halal;
    }

    public List<MenuItem> getItems() { return java.util.Collections.unmodifiableList(items); }
    public void setItems(List<MenuItem> items) {
        List<MenuItem> replacement = items == null ? new ArrayList<>() : new ArrayList<>(items);
        for (MenuItem item : new ArrayList<>(this.items)) {
            removeItem(item);
        }
        for (MenuItem item : replacement) {
            addItem(item);
        }
    }
    public void addItem(MenuItem item) {
        java.util.Objects.requireNonNull(item, "item");
        if (!items.contains(item)) {
            items.add(item);
        }
        if (item.getMenu() != this) {
            item.setMenu(this);
        }
    }
    public void removeItem(MenuItem item) {
        if (items.remove(item) && item.getMenu() == this) {
            item.setMenu(null);
        }
    }
    public boolean isKosher() { return kosher; }
    public void setKosher(boolean kosher) { this.kosher = kosher; }
    public boolean isHalal() { return halal; }
    public void setHalal(boolean halal) { this.halal = halal; }
    public void updateItem(MenuItem item) { throw new UnsupportedOperationException("Not implemented"); }
}
