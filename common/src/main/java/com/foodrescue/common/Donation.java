package com.foodrescue.common;

import jakarta.persistence.*;

import com.foodrescue.common.enums.AssignmentMode;
import com.foodrescue.common.enums.DonationStatus;
import com.foodrescue.common.enums.StorageRequirement;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.time.LocalDateTime;
import java.time.Duration;

@Entity
@Table(name = "donations")
public class Donation {
    protected Donation() { }

    public static Donation draft(UUID restaurantId) {
        Donation draft = new Donation();
        draft.restaurantId = restaurantId;
        return draft;
    }

    @Id
    @Column(columnDefinition = "char(36)")
    private UUID id;
    @Column(name = "restaurant_id", columnDefinition = "char(36)")
    private UUID restaurantId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "restaurant_id", insertable = false, updatable = false)
    private Restaurant restaurant;
    @Column(name = "organization_id", columnDefinition = "char(36)")
    private UUID organizationId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "organization_id", insertable = false, updatable = false)
    private Organization organization;
    @Column(name = "volunteer_id", columnDefinition = "char(36)")
    private UUID volunteerId;

    // Fresh reservation token, then the latest handover ID. Retain after transfer to reject replays.
    @Column(columnDefinition = "char(36)")
    private UUID transportAttemptId;

    public UUID getTransportAttemptId() { return transportAttemptId; }
    public void setTransportAttemptId(UUID id) { transportAttemptId = id; }

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "volunteer_id", insertable = false, updatable = false)
    private Volunteer volunteer;
    @OneToMany(mappedBy = "donation", cascade = {CascadeType.PERSIST, CascadeType.MERGE})
    private List<DonationItem> items = new ArrayList<>();
    @Enumerated(EnumType.STRING)
    private DonationStatus status;
    @Enumerated(EnumType.STRING)
    private AssignmentMode assignmentMode;
    @Embedded
    @AttributeOverrides({
        @AttributeOverride(name = "latitude", column = @Column(name = "pickup_latitude")),
        @AttributeOverride(name = "longitude", column = @Column(name = "pickup_longitude")),
        @AttributeOverride(name = "label", column = @Column(name = "pickup_label")),
        @AttributeOverride(name = "address.street", column = @Column(name = "pickup_address_street")),
        @AttributeOverride(name = "address.city", column = @Column(name = "pickup_address_city")),
        @AttributeOverride(name = "address.stateOrRegion", column = @Column(name = "pickup_address_state_or_region")),
        @AttributeOverride(name = "address.postalCode", column = @Column(name = "pickup_address_postal_code")),
        @AttributeOverride(name = "address.country", column = @Column(name = "pickup_address_country"))
    })
    private Location pickupLocation;
    @Embedded
    @AttributeOverrides({
        @AttributeOverride(name = "latitude", column = @Column(name = "dropoff_latitude")),
        @AttributeOverride(name = "longitude", column = @Column(name = "dropoff_longitude")),
        @AttributeOverride(name = "label", column = @Column(name = "dropoff_label")),
        @AttributeOverride(name = "address.street", column = @Column(name = "dropoff_address_street")),
        @AttributeOverride(name = "address.city", column = @Column(name = "dropoff_address_city")),
        @AttributeOverride(name = "address.stateOrRegion", column = @Column(name = "dropoff_address_state_or_region")),
        @AttributeOverride(name = "address.postalCode", column = @Column(name = "dropoff_address_postal_code")),
        @AttributeOverride(name = "address.country", column = @Column(name = "dropoff_address_country"))
    })
    private Location dropoffLocation;
    // Consumption deadline, independent of the latest pickup time.
    private LocalDateTime expiresAt;
    private LocalDateTime preparedAt;
    private String foodCondition;
    private String freshness;
    private String packaging;
    private String handlingDeclaration;
    @Enumerated(EnumType.STRING)
    private StorageRequirement storageRequirement;
    private Boolean bringContainers;
    private Boolean returnContainers;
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

    public Donation(UUID id, UUID restaurantId, UUID organizationId, UUID volunteerId, List<DonationItem> items, DonationStatus status, AssignmentMode assignmentMode, Location pickupLocation, Location dropoffLocation, LocalDateTime expiresAt, LocalDateTime createdAt, LocalDateTime updatedAt, LocalDateTime earliestPickupAt, LocalDateTime latestPickupAt, Duration maxDeliveryDuration, LocalDateTime originalPickupAt, LocalDateTime assignmentRequestedAt, LocalDateTime awaitingConfirmationSince, LocalDateTime transporterConfirmedAt, LocalDateTime organizationConfirmedAt) {
        this.id = id;
        this.restaurantId = restaurantId;
        this.organizationId = organizationId;
        this.volunteerId = volunteerId;
        setItems(items);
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

    @PrePersist
    protected void assignId() {
        if (id == null) {
            id = UUID.randomUUID();
        }
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public UUID getRestaurantId() { return restaurantId; }
    public void setRestaurantId(UUID restaurantId) {
        this.restaurantId = restaurantId;
        this.restaurant = null;
    }
    public Restaurant getRestaurant() { return restaurant; }
    public UUID getOrganizationId() { return organizationId; }
    public void setOrganizationId(UUID organizationId) {
        this.organizationId = organizationId;
        this.organization = null;
    }
    public Organization getOrganization() { return organization; }
    public UUID getVolunteerId() { return volunteerId; }
    public void setVolunteerId(UUID volunteerId) {
        this.volunteerId = volunteerId;
        this.volunteer = null;
    }
    public Volunteer getVolunteer() { return volunteer; }
    public List<DonationItem> getItems() { return java.util.Collections.unmodifiableList(items); }
    public void setItems(List<DonationItem> items) {
        List<DonationItem> replacement = items == null ? new ArrayList<>() : new ArrayList<>(items);
        for (DonationItem item : new ArrayList<>(this.items)) {
            removeItem(item);
        }
        for (DonationItem item : replacement) {
            addItem(item);
        }
    }
    public void addItem(DonationItem item) {
        java.util.Objects.requireNonNull(item, "item");
        if (!items.contains(item)) {
            items.add(item);
        }
        if (item.getDonation() != this) {
            item.setDonation(this);
        }
    }
    public void removeItem(DonationItem item) {
        if (items.remove(item) && item.getDonation() == this) {
            item.setDonation(null);
        }
    }
    public DonationStatus getStatus() { return status; }
    public void setStatus(DonationStatus status) {
        // Restoring a blocked pending reservation resumes the same assignment window.
        if (status == DonationStatus.AVAILABLE || status == DonationStatus.EXPIRED
                || (status == DonationStatus.PENDING_ASSIGNMENT && this.status != DonationStatus.BLOCKED)) {
            // Release, expiry and new assignment invalidate the pointer. Incident history remains in its own rows.
            transportAttemptId = null;
        }
        this.status = status;
    }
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
    public LocalDateTime getPreparedAt() { return preparedAt; }
    public void setPreparedAt(LocalDateTime preparedAt) { this.preparedAt = preparedAt; }
    public String getFoodCondition() { return foodCondition; }
    public void setFoodCondition(String foodCondition) { this.foodCondition = foodCondition; }
    public String getFreshness() { return freshness; }
    public void setFreshness(String freshness) { this.freshness = freshness; }
    public String getPackaging() { return packaging; }
    public void setPackaging(String packaging) { this.packaging = packaging; }
    public String getHandlingDeclaration() { return handlingDeclaration; }
    public void setHandlingDeclaration(String handlingDeclaration) { this.handlingDeclaration = handlingDeclaration; }
    public StorageRequirement getStorageRequirement() { return storageRequirement; }
    public void setStorageRequirement(StorageRequirement storageRequirement) { this.storageRequirement = storageRequirement; }
    public Boolean getBringContainers() { return bringContainers; }
    public void setBringContainers(Boolean bringContainers) { this.bringContainers = bringContainers; }
    public Boolean getReturnContainers() { return returnContainers; }
    public void setReturnContainers(Boolean returnContainers) { this.returnContainers = returnContainers; }

    /** Treat weightKg as the unit weight of each donation item. */
    public double totalWeightKg() {
        double total = 0;
        for (DonationItem item : items) {
            if (item.getQuantity() <= 0 || !Double.isFinite(item.getWeightKg())
                    || item.getWeightKg() <= 0) {
                throw new IllegalStateException("Invalid donation quantity or weight.");
            }
            total += item.getQuantity() * item.getWeightKg();
        }
        return total;
    }

    public boolean isExpired() {
        return isExpiredAt(LocalDateTime.now());
    }

    public boolean isExpiredAt(LocalDateTime now) {
        return status == DonationStatus.EXPIRED
                || (expiresAt != null && !now.isBefore(expiresAt))
                || (originalPickupAt == null && latestPickupAt != null && now.isAfter(latestPickupAt));
    }
}
