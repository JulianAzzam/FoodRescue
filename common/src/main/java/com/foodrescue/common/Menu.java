package com.foodrescue.common;

import java.util.ArrayList;
import java.util.UUID;
import java.time.LocalDateTime;
import java.time.Duration;

public class Menu {
    private ArrayList<MenuItem> items;
    private boolean kosher;
    private boolean halal;

    public Menu(ArrayList<MenuItem> items, boolean kosher, boolean halal) {
        this.items = items;
        this.kosher = kosher;
        this.halal = halal;
    }

    public ArrayList<MenuItem> getItems() { return items; }
    public void setItems(ArrayList<MenuItem> items) { this.items = items; }
    public boolean isKosher() { return kosher; }
    public void setKosher(boolean kosher) { this.kosher = kosher; }
    public boolean isHalal() { return halal; }
    public void setHalal(boolean halal) { this.halal = halal; }
    public void updateItem(MenuItem item) { throw new UnsupportedOperationException("Not implemented"); }
}
