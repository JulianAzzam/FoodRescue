package com.foodrescue.common.communication;

import com.foodrescue.common.enums.AssignmentMode;
import com.foodrescue.common.enums.StorageRequirement;

import java.io.Serializable;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/** A null pickup location uses the restaurant's saved pickup point or registration address. */
public record CreateDonationRequest(
        UUID restaurantId, List<Selection> items, PickupLocation pickup, AssignmentMode assignmentMode,
        LocalDateTime preparedAt, LocalDateTime earliestPickupAt, LocalDateTime latestPickupAt,
        LocalDateTime expiresAt, Duration maxDeliveryDuration, StorageRequirement storageRequirement,
        String foodCondition, String freshness, String packaging, String handlingDeclaration,
        boolean bringContainers, boolean returnContainers) implements Serializable {

    public CreateDonationRequest {
        items = List.copyOf(items);
    }

    public record Selection(UUID menuItemId, int quantity, double unitWeightKg) implements Serializable { }
}
