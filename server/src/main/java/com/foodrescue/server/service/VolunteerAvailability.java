package com.foodrescue.server.service;

import com.foodrescue.common.Donation;
import com.foodrescue.common.Volunteer;
import com.foodrescue.common.enums.AccountStatus;
import com.foodrescue.common.enums.DonationStatus;
import com.foodrescue.common.enums.StorageRequirement;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.UUID;

/** Assignment callers lock the volunteer before checking competing reservations. */
public final class VolunteerAvailability {
    private VolunteerAvailability() {}

    static boolean coldChain(Donation d, boolean requested) {
        return d.getStorageRequirement() == null ? requested
                : d.getStorageRequirement() != StorageRequirement.AMBIENT;
    }

    public static boolean eligible(EntityManager em, Donation d, Volunteer v, UUID attempt, boolean requested) {
        // The vehicle model has no separate freezer certification.
        if (v == null || v.getAccountStatus() != AccountStatus.ACCEPTED
                || d.getStorageRequirement() == StorageRequirement.FROZEN
                || v.getVehicle() == null || !v.getVehicle().canCarry(d.totalWeightKg(), coldChain(d, requested))) {
            return false;
        }
        return em.createQuery("""
                select count(d) from Donation d
                where (d.volunteerId = :id and d.status in :active)
                   or (d.status in :held and exists (
                       select h.id from TransportHandover h
                       where h.id = d.transportAttemptId and (:attempt is null or h.id <> :attempt) and h.replacementVolunteerId = :id
                       and (h.outgoingConfirmedAt is null or h.replacementConfirmedAt is null)))
                """, Long.class)
                .setParameter("id", v.getId()).setParameter("attempt", attempt)
                .setParameter("active", List.of(DonationStatus.PENDING_ASSIGNMENT, DonationStatus.RESERVED,
                        DonationStatus.IN_TRANSIT, DonationStatus.ON_HOLD, DonationStatus.AWAITING_CONFIRMATION,
                        DonationStatus.BLOCKED))
                .setParameter("held", List.of(DonationStatus.ON_HOLD, DonationStatus.BLOCKED))
                .getSingleResult() == 0;
    }

}
