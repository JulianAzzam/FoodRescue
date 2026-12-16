package com.foodrescue.common.communication;

import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.UUID;

/** Null filter values leave that criterion unrestricted. Quantities count units, not kg. */
public record DonationSearch(UUID organizationId, Mode mode, String category, Double maxDistanceKm,
                             Long minQuantity, Long maxQuantity, LocalDateTime pickupDeadlineFrom,
                             LocalDateTime pickupDeadlineTo, Sort sort, boolean descending) implements Serializable {
    public enum Mode { MATCHING, ALL }
    public enum Sort { DISTANCE, CATEGORY, QUANTITY, LATEST_PICKUP }

    public DonationSearch(UUID organizationId, Mode mode) {
        this(organizationId, mode, null, null, null, null, null, null, Sort.LATEST_PICKUP, false);
    }

    public DonationSearch {
        if (organizationId == null || mode == null || sort == null) {
            throw new IllegalArgumentException("Organization, display mode and sort field are required");
        }
        category = category == null || category.isBlank() ? null : category.strip();
        if (maxDistanceKm != null && (!Double.isFinite(maxDistanceKm) || maxDistanceKm < 0)) {
            throw new IllegalArgumentException("Invalid distance");
        }
        if ((minQuantity != null && minQuantity < 0) || (maxQuantity != null && maxQuantity < 0)
                || (minQuantity != null && maxQuantity != null && minQuantity > maxQuantity)) {
            throw new IllegalArgumentException("Invalid quantity range");
        }
        if (pickupDeadlineFrom != null && pickupDeadlineTo != null && pickupDeadlineFrom.isAfter(pickupDeadlineTo)) {
            throw new IllegalArgumentException("Invalid pickup deadline range");
        }
    }
}
