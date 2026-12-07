package com.foodrescue.common;

import java.util.ArrayList;
import java.util.UUID;
import java.time.LocalDateTime;
import java.time.Duration;

public class Vehicle {
    private UUID id;
    private String type;
    private double capacityKg;
    private boolean hasRefrigeration;
    private String licensePlate;

    public Vehicle(UUID id, String type, double capacityKg, boolean hasRefrigeration, String licensePlate) {
        this.id = id;
        this.type = type;
        this.capacityKg = capacityKg;
        this.hasRefrigeration = hasRefrigeration;
        this.licensePlate = licensePlate;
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
    public boolean canCarry(double weightKg, boolean needsColdChain) { throw new UnsupportedOperationException("Not implemented"); }
}
