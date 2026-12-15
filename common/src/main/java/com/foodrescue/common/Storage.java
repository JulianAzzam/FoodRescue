package com.foodrescue.common;

import jakarta.persistence.*;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.time.LocalDateTime;
import java.time.Duration;

@Entity
@Table(name = "storages")
public class Storage {
    protected Storage() { }

    @Id
    @Column(columnDefinition = "binary(16)")
    private UUID id;
    private double capacityKg;
    private double currentLoadKg;
    private boolean hasRefrigeration;
    private boolean hasFreezer;
    private double temperatureCelsius;

    public Storage(UUID id, double capacityKg, double currentLoadKg, boolean hasRefrigeration, boolean hasFreezer, double temperatureCelsius) {
        this.id = id;
        this.capacityKg = capacityKg;
        this.currentLoadKg = currentLoadKg;
        this.hasRefrigeration = hasRefrigeration;
        this.hasFreezer = hasFreezer;
        this.temperatureCelsius = temperatureCelsius;
    }

    @PrePersist
    protected void assignId() {
        if (id == null) {
            id = UUID.randomUUID();
        }
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public double getCapacityKg() { return capacityKg; }
    public void setCapacityKg(double capacityKg) { this.capacityKg = capacityKg; }
    public double getCurrentLoadKg() { return currentLoadKg; }
    public void setCurrentLoadKg(double currentLoadKg) { this.currentLoadKg = currentLoadKg; }
    public boolean isHasRefrigeration() { return hasRefrigeration; }
    public void setHasRefrigeration(boolean hasRefrigeration) { this.hasRefrigeration = hasRefrigeration; }
    public boolean isHasFreezer() { return hasFreezer; }
    public void setHasFreezer(boolean hasFreezer) { this.hasFreezer = hasFreezer; }
    public double getTemperatureCelsius() { return temperatureCelsius; }
    public void setTemperatureCelsius(double temperatureCelsius) { this.temperatureCelsius = temperatureCelsius; }
    public double availableCapacityKg() {
        if (!Double.isFinite(capacityKg) || !Double.isFinite(currentLoadKg) || currentLoadKg < 0) {
            return 0;
        }
        return Math.max(0, capacityKg - currentLoadKg);
    }

    public boolean canStore(Donation donation) {
        return storageRestrictions(donation).isEmpty();
    }

    public List<String> storageRestrictions(Donation donation) {
        if (donation == null || donation.getStorageRequirement() == null) {
            return List.of("Missing storage requirement");
        }
        List<String> reasons = new ArrayList<>();
        double weight = donation.totalWeightKg();
        double remaining = availableCapacityKg();
        if (!(weight > 0 && remaining > 0 && weight <= remaining + 1e-9)) {
            reasons.add("Insufficient storage capacity");
        }
        switch (donation.getStorageRequirement()) {
            case REFRIGERATED -> { if (!hasRefrigeration) reasons.add("Refrigeration required"); }
            case FROZEN -> { if (!hasFreezer) reasons.add("Freezer required"); }
            case AMBIENT -> { }
        }
        return reasons;
    }
}
