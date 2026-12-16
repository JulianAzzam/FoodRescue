package com.foodrescue.common.communication;

import com.foodrescue.common.enums.AssignmentMode;
import com.foodrescue.common.enums.DonationStatus;
import com.foodrescue.common.enums.StorageRequirement;

import java.io.Serializable;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/** Published snapshot shared by the creation response and the details screen. */
public record DonationDetails(
        UUID donationId, UUID restaurantId, DonationStatus status, LocalDateTime createdAt,
        List<Item> items, double totalWeightKg, PickupLocation pickup, AssignmentMode assignmentMode,
        LocalDateTime preparedAt, LocalDateTime earliestPickupAt, LocalDateTime latestPickupAt,
        LocalDateTime expiresAt, Duration maxDeliveryDuration, StorageRequirement storageRequirement,
        String foodCondition, String freshness, String packaging, String handlingDeclaration,
        boolean bringContainers, boolean returnContainers) implements Serializable {

    public DonationDetails {
        items = List.copyOf(items);
    }

    public record Item(UUID donationItemId, DonationMenuItem food, int quantity, double unitWeightKg)
            implements Serializable { }
}
