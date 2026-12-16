package com.foodrescue.common;

import jakarta.persistence.*;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.time.LocalDateTime;
import java.time.Duration;

@Entity
@Table(name = "vehicles")
public class Vehicle {
    protected Vehicle() { }

    @Id
    @Column(columnDefinition = "binary(16)")
    private UUID id;
    private String type;
    private double capacityKg;
    private boolean hasRefrigeration;
    @Column(unique = true)
    private String licensePlate;

    public Vehicle(UUID id, String type, double capacityKg, boolean hasRefrigeration, String licensePlate) {
        this.id = id;
        this.type = type;
        this.capacityKg = capacityKg;
        this.hasRefrigeration = hasRefrigeration;
        this.licensePlate = licensePlate;
    }

    @PrePersist
    protected void assignId() {
        if (id == null) {
            id = UUID.randomUUID();
        }
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public String getType() { return type; }
    public void setType(String type) { this.type = type; }
    public double getCapacityKg() { return capacityKg; }
    public void setCapacityKg(double capacityKg) { this.capacityKg = capacityKg; }
    public boolean isHasRefrigeration() { return hasRefrigeration; }
    public void setHasRefrigeration(boolean hasRefrigeration) { this.hasRefrigeration = hasRefrigeration; }
    public String getLicensePlate() { return licensePlate; }
    public void setLicensePlate(String licensePlate) { this.licensePlate = licensePlate; }
    public boolean canCarry(double weightKg, boolean needsColdChain) {
        return Double.isFinite(weightKg) && weightKg > 0
                && Double.isFinite(capacityKg) && capacityKg >= weightKg
                && (!needsColdChain || hasRefrigeration);
    }
}
