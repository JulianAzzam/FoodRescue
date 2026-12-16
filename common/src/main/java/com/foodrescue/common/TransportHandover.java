package com.foodrescue.common;

import jakarta.persistence.*;

import java.time.LocalDateTime;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "transport_handovers")
public class TransportHandover {

    @Id
    @Column(columnDefinition = "binary(16)")
    private UUID id;

    @Column(name = "incident_id", nullable = false,
            columnDefinition = "binary(16)")
    private UUID incidentId;

    @Column(name = "donation_id", nullable = false,
            columnDefinition = "binary(16)")
    private UUID donationId;

    @Column(name = "outgoing_volunteer_id", nullable = false,
            columnDefinition = "binary(16)")
    private UUID outgoingVolunteerId;

    @Column(name = "replacement_volunteer_id",
            columnDefinition = "binary(16)")
    private UUID replacementVolunteerId;

    @Embedded
    private Location foodLocation;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    private LocalDateTime replacementAssignedAt;

    private LocalDateTime offeredAt;
    private Boolean needsColdChain;
    private LocalDateTime offerWithdrawnAt;
    private LocalDateTime withdrawnAt;
    @Column(columnDefinition = "binary(16)")
    private UUID withdrawnBy;
    private boolean beforePickup;

    public boolean isBeforePickup() { return beforePickup; }
    public LocalDateTime getWithdrawnAt() { return withdrawnAt; }
    public UUID getWithdrawnBy() { return withdrawnBy; }

    public TransportHandover withdraw(UUID organizationId, LocalDateTime now) {
        if (beforePickup || replacementVolunteerId == null || isFullyConfirmed() || withdrawnAt != null) {
            throw new IllegalStateException("No pending assignment.");
        }
        withdrawnAt = now;
        withdrawnBy = organizationId;
        TransportHandover next = new TransportHandover(incidentId, donationId, outgoingVolunteerId,
                foodLocation, now, false);
        next.needsColdChain = needsColdChain;
        return next;
    }

    public LocalDateTime getOfferWithdrawnAt() { return offerWithdrawnAt; }

    public void openOffer(boolean needsColdChain, LocalDateTime now) {
        if (offeredAt != null || replacementVolunteerId != null) {
            throw new IllegalStateException("Replacement already offered or assigned.");
        }
        this.offeredAt = Objects.requireNonNull(now);
        this.needsColdChain = needsColdChain;
    }

    public LocalDateTime getOfferedAt() { return offeredAt; }
    public Boolean getNeedsColdChain() { return needsColdChain; }

    public void assignDirectly(UUID volunteerId, boolean needsColdChain, LocalDateTime now) {
        if (offeredAt != null && !Objects.equals(this.needsColdChain, needsColdChain)) {
            throw new IllegalArgumentException("Cannot change equipment requirements on an open offer.");
        }
        assignReplacement(volunteerId, now);
        if (offeredAt != null) {
            offerWithdrawnAt = now;
        }
        this.needsColdChain = needsColdChain;
    }

    private LocalDateTime outgoingConfirmedAt;

    private LocalDateTime replacementConfirmedAt;

    protected TransportHandover() {
    }

    public TransportHandover(
            UUID incidentId,
            UUID donationId,
            UUID outgoingVolunteerId,
            Location foodLocation,
            LocalDateTime createdAt, boolean beforePickup) {
        this.beforePickup = beforePickup;

        this.id = UUID.randomUUID();
        this.incidentId = Objects.requireNonNull(incidentId);
        this.donationId = Objects.requireNonNull(donationId);
        this.outgoingVolunteerId =
                Objects.requireNonNull(outgoingVolunteerId);
        this.foodLocation = Objects.requireNonNull(foodLocation);
        this.createdAt = Objects.requireNonNull(createdAt);
    }

    public void assignReplacement(
            UUID replacementVolunteerId,
            LocalDateTime assignedAt) {

        Objects.requireNonNull(replacementVolunteerId);
        Objects.requireNonNull(assignedAt);

        if (outgoingVolunteerId.equals(replacementVolunteerId)) {
            throw new IllegalArgumentException(
                    "Replacement must be a different volunteer."
            );
        }

        if (this.replacementVolunteerId != null) {
            throw new IllegalStateException(
                    "A replacement is already assigned."
            );
        }

        this.replacementVolunteerId = replacementVolunteerId;
        this.replacementAssignedAt = assignedAt;
    }

    public void confirmHandover(
            UUID volunteerId,
            LocalDateTime confirmedAt) {

        Objects.requireNonNull(volunteerId);
        Objects.requireNonNull(confirmedAt);

        if (replacementVolunteerId == null) {
            throw new IllegalStateException(
                    "No replacement has been assigned."
            );
        }

        if (outgoingVolunteerId.equals(volunteerId)) {

            if (outgoingConfirmedAt == null) {
                outgoingConfirmedAt = confirmedAt;
            }

        } else if (replacementVolunteerId.equals(volunteerId)) {

            if (replacementConfirmedAt == null) {
                replacementConfirmedAt = confirmedAt;
            }

        } else {
            throw new IllegalArgumentException(
                    "Volunteer is not part of this handover."
            );
        }
    }

    public boolean isFullyConfirmed() {
        return outgoingConfirmedAt != null
                && replacementConfirmedAt != null;
    }

    public UUID getId() {
        return id;
    }

    public UUID getIncidentId() {
        return incidentId;
    }

    public UUID getDonationId() {
        return donationId;
    }

    public UUID getOutgoingVolunteerId() {
        return outgoingVolunteerId;
    }

    public UUID getReplacementVolunteerId() {
        return replacementVolunteerId;
    }

    public Location getFoodLocation() {
        return foodLocation;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getReplacementAssignedAt() {
        return replacementAssignedAt;
    }

    public LocalDateTime getOutgoingConfirmedAt() {
        return outgoingConfirmedAt;
    }

    public LocalDateTime getReplacementConfirmedAt() {
        return replacementConfirmedAt;
    }
}
