package com.foodrescue.common.communication;

import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/** Discovery information without Hibernate associations or account credentials. */
public record DonationSummary(UUID donationId, String pickupLabel, Double distanceKm,
                              List<String> categories, long quantity, double weightKg,
                              LocalDateTime latestPickupAt, LocalDateTime expiresAt,
                              List<String> restrictions, List<String> preferenceMismatches) implements Serializable {
    public DonationSummary {
        categories = List.copyOf(categories);
        restrictions = List.copyOf(restrictions);
        preferenceMismatches = List.copyOf(preferenceMismatches);
    }

    public boolean eligible() { return restrictions.isEmpty(); }
    public boolean matches() { return eligible() && preferenceMismatches.isEmpty(); }
}
