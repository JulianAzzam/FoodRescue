package com.foodrescue.common;

import com.foodrescue.common.enums.AssignmentMode;
import com.foodrescue.common.enums.DonationStatus;

import java.util.ArrayList;
import java.util.UUID;
import java.time.LocalDateTime;
import java.time.Duration;

public class Donation {
    private UUID id;
    private UUID restaurantId;
    private UUID organizationId;
    private UUID volunteerId;
    private ArrayList<DonationItem> items;
    private DonationStatus status;
    private AssignmentMode assignmentMode;
    private Location pickupLocation;
    private Location dropoffLocation;
    private LocalDateTime expiresAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private LocalDateTime earliestPickupAt;
    private LocalDateTime latestPickupAt;
    private Duration maxDeliveryDuration;
    private LocalDateTime originalPickupAt;
    private LocalDateTime assignmentRequestedAt;
    private LocalDateTime awaitingConfirmationSince;
    private LocalDateTime transporterConfirmedAt;
    private LocalDateTime organizationConfirmedAt;

    public Donation(UUID id, UUID restaurantId, UUID organizationId, UUID volunteerId, ArrayList<DonationItem> items, DonationStatus status, AssignmentMode assignmentMode, Location pickupLocation, Location dropoffLocation, LocalDateTime expiresAt, LocalDateTime createdAt, LocalDateTime updatedAt, LocalDateTime earliestPickupAt, LocalDateTime latestPickupAt, Duration maxDeliveryDuration, LocalDateTime originalPickupAt, LocalDateTime assignmentRequestedAt, LocalDateTime awaitingConfirmationSince, LocalDateTime transporterConfirmedAt, LocalDateTime organizationConfirmedAt) {
        this.id = id;
        this.restaurantId = restaurantId;
        this.organizationId = organizationId;
        this.volunteerId = volunteerId;
        this.items = items;
        this.status = status;
        this.assignmentMode = assignmentMode;
        this.pickupLocation = pickupLocation;
        this.dropoffLocation = dropoffLocation;
        this.expiresAt = expiresAt;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
        this.earliestPickupAt = earliestPickupAt;
        this.latestPickupAt = latestPickupAt;
        this.maxDeliveryDuration = maxDeliveryDuration;
        this.originalPickupAt = originalPickupAt;
        this.assignmentRequestedAt = assignmentRequestedAt;
        this.awaitingConfirmationSince = awaitingConfirmationSince;
        this.transporterConfirmedAt = transporterConfirmedAt;
        this.organizationConfirmedAt = organizationConfirmedAt;
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public UUID getRestaurantId() { return restaurantId; }
    public void setRestaurantId(UUID restaurantId) { this.restaurantId = restaurantId; }
    public UUID getOrganizationId() { return organizationId; }
    public void setOrganizationId(UUID organizationId) { this.organizationId = organizationId; }
    public UUID getVolunteerId() { return volunteerId; }
    public void setVolunteerId(UUID volunteerId) { this.volunteerId = volunteerId; }
    public ArrayList<DonationItem> getItems() { return items; }
    public void setItems(ArrayList<DonationItem> items) { this.items = items; }
    public DonationStatus getStatus() { return status; }
    public void setStatus(DonationStatus status) { this.status = status; }
    public AssignmentMode getAssignmentMode() { return assignmentMode; }
    public void setAssignmentMode(AssignmentMode assignmentMode) { this.assignmentMode = assignmentMode; }
    public Location getPickupLocation() { return pickupLocation; }
    public void setPickupLocation(Location pickupLocation) { this.pickupLocation = pickupLocation; }
    public Location getDropoffLocation() { return dropoffLocation; }
    public void setDropoffLocation(Location dropoffLocation) { this.dropoffLocation = dropoffLocation; }
    public LocalDateTime getExpiresAt() { return expiresAt; }
    public void setExpiresAt(LocalDateTime expiresAt) { this.expiresAt = expiresAt; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
    public LocalDateTime getEarliestPickupAt() { return earliestPickupAt; }
    public void setEarliestPickupAt(LocalDateTime earliestPickupAt) { this.earliestPickupAt = earliestPickupAt; }
    public LocalDateTime getLatestPickupAt() { return latestPickupAt; }
    public void setLatestPickupAt(LocalDateTime latestPickupAt) { this.latestPickupAt = latestPickupAt; }
    public Duration getMaxDeliveryDuration() { return maxDeliveryDuration; }
    public void setMaxDeliveryDuration(Duration maxDeliveryDuration) { this.maxDeliveryDuration = maxDeliveryDuration; }
    public LocalDateTime getOriginalPickupAt() { return originalPickupAt; }
    public void setOriginalPickupAt(LocalDateTime originalPickupAt) { this.originalPickupAt = originalPickupAt; }
    public LocalDateTime getAssignmentRequestedAt() { return assignmentRequestedAt; }
    public void setAssignmentRequestedAt(LocalDateTime assignmentRequestedAt) { this.assignmentRequestedAt = assignmentRequestedAt; }
    public LocalDateTime getAwaitingConfirmationSince() { return awaitingConfirmationSince; }
    public void setAwaitingConfirmationSince(LocalDateTime awaitingConfirmationSince) { this.awaitingConfirmationSince = awaitingConfirmationSince; }
    public LocalDateTime getTransporterConfirmedAt() { return transporterConfirmedAt; }
    public void setTransporterConfirmedAt(LocalDateTime transporterConfirmedAt) { this.transporterConfirmedAt = transporterConfirmedAt; }
    public LocalDateTime getOrganizationConfirmedAt() { return organizationConfirmedAt; }
    public void setOrganizationConfirmedAt(LocalDateTime organizationConfirmedAt) { this.organizationConfirmedAt = organizationConfirmedAt; }
    public double totalWeightKg() { throw new UnsupportedOperationException("Not implemented"); }
    public boolean isExpired() { throw new UnsupportedOperationException("Not implemented"); }
}
