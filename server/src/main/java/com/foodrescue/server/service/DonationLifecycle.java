package com.foodrescue.server.service;

import com.foodrescue.common.Donation;
import com.foodrescue.common.Organization;
import com.foodrescue.common.enums.AssignmentMode;
import com.foodrescue.common.enums.DonationStatus;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.UUID;

import static com.foodrescue.common.enums.DonationStatus.*;

/** Applies the reservation, pickup, and delivery rules. */
public final class DonationLifecycle {
    private static final Duration CONFIRMATION_WINDOW = Duration.ofMinutes(15);
    private static final Duration ORGANIZATION_ASSIGNMENT_WINDOW = Duration.ofMinutes(9);
    private static final Duration RESTAURANT_REQUEST_WINDOW = Duration.ofMinutes(8);

    public void requestReservation(Donation donation, Organization organization, AssignmentMode mode, LocalDateTime now) {
        if (advanceDeadlines(donation, now) && donation.getStatus() == EXPIRED) {
            return;
        }
        requireStatus(donation, AVAILABLE);
        if (donation.getAssignmentMode() == AssignmentMode.RESTAURANT_DELIVER
                && mode != AssignmentMode.RESTAURANT_DELIVER) {
            throw new IllegalStateException("The restaurant must publish this donation for volunteer delivery.");
        }
        // The initial token distinguishes two reservations even with the same carrier.
        donation.setTransportAttemptId(UUID.randomUUID());
        donation.setOrganizationId(organization.getId());
        donation.setDropoffLocation(organization.getLocation());
        donation.setAssignmentMode(mode);
        donation.setAssignmentRequestedAt(now);
        changeStatus(donation, PENDING_ASSIGNMENT, now);
    }

    public boolean canAssignVolunteer(Donation donation, AssignmentMode mode, LocalDateTime now) {
        if (advanceDeadlines(donation, now)) {
            return false;
        }
        requireStatus(donation, PENDING_ASSIGNMENT);
        if (donation.getAssignmentMode() != mode) {
            throw new IllegalStateException("This reservation uses a different assignment method.");
        }
        return true;
    }

    public void assignVolunteer(Donation donation, UUID volunteerId, LocalDateTime now) {
        donation.setVolunteerId(volunteerId);
        changeStatus(donation, RESERVED, now);
    }

    public void acceptRestaurantDelivery(Donation donation, UUID organizationId, LocalDateTime now) {
        requireActor(organizationId, donation.getOrganizationId());
        requireStatus(donation, PENDING_ASSIGNMENT);
        if (donation.getAssignmentMode() != AssignmentMode.RESTAURANT_DELIVER) {
            throw new IllegalStateException("This reservation does not use restaurant delivery.");
        }
        if (!advanceDeadlines(donation, now)) {
            changeStatus(donation, RESERVED, now);
        }
    }

    public void publishForVolunteerDelivery(Donation donation, UUID restaurantId, LocalDateTime now) {
        requireActor(restaurantId, donation.getRestaurantId());
        advanceDeadlines(donation, now);
        if (donation.getStatus() == EXPIRED) {
            return;
        }
        requireStatus(donation, AVAILABLE);
        donation.setAssignmentMode(null);
        donation.setUpdatedAt(now);
    }

    public void cancelReservation(Donation donation, UUID organizationId, LocalDateTime now) {
        requireActor(organizationId, donation.getOrganizationId());
        DonationStatus status = donation.getStatus();
        // A deadline refresh may already have expired a reservation before the cancellation arrives.
        if ((status != PENDING_ASSIGNMENT && status != RESERVED && status != EXPIRED)
                || donation.getOriginalPickupAt() != null) {
            throw new IllegalStateException("Only a reservation before pickup can be cancelled.");
        }

        boolean expired = donation.isExpiredAt(now);
        releaseReservation(donation, expired ? EXPIRED : AVAILABLE, now);
    }

    private static void releaseReservation(Donation donation, DonationStatus nextStatus, LocalDateTime now) {
        donation.setTransportAttemptId(null);
        donation.setOrganizationId(null);
        donation.setVolunteerId(null);
        donation.setAssignmentMode(null);
        donation.setAssignmentRequestedAt(null);
        donation.setDropoffLocation(null);
        changeStatus(donation, nextStatus, now);
    }

    public void confirmPickup(Donation donation, UUID actorId, LocalDateTime now) {
        requireActor(actorId, transporterId(donation));
        requireStatus(donation, RESERVED);
        if (advanceDeadlines(donation, now)) {
            return;
        }
        if (donation.getEarliestPickupAt() != null && now.isBefore(donation.getEarliestPickupAt())) {
            throw new IllegalStateException("The pickup window has not started.");
        }
        donation.setOriginalPickupAt(now);
        changeStatus(donation, IN_TRANSIT, now);
    }

    public void confirmArrival(Donation donation, UUID actorId, LocalDateTime now) {
        requireActor(actorId, transporterId(donation));
        requireConfirmationState(donation);
        if (advanceDeadlines(donation, now) || donation.getTransporterConfirmedAt() != null) {
            return;
        }
        donation.setTransporterConfirmedAt(now);
        finishConfirmation(donation, now);
    }

    public void confirmReceipt(Donation donation, UUID actorId, LocalDateTime now) {
        requireActor(actorId, donation.getOrganizationId());
        requireConfirmationState(donation);
        if (advanceDeadlines(donation, now) || donation.getOrganizationConfirmedAt() != null) {
            return;
        }
        donation.setOrganizationConfirmedAt(now);
        finishConfirmation(donation, now);
    }

    public boolean advanceDeadlines(Donation donation, LocalDateTime now) {
        DonationStatus status = donation.getStatus();
        if ((status == AVAILABLE || status == PENDING_ASSIGNMENT || status == RESERVED)
                && donation.isExpiredAt(now)) {
            releaseReservation(donation, EXPIRED, now);
            return true;
        }
        LocalDateTime requestedAt = donation.getAssignmentRequestedAt();
        Duration assignmentWindow = donation.getAssignmentMode() == AssignmentMode.RESTAURANT_DELIVER
                ? RESTAURANT_REQUEST_WINDOW : ORGANIZATION_ASSIGNMENT_WINDOW;
        if (status == PENDING_ASSIGNMENT && requestedAt != null
                && !now.isBefore(requestedAt.plus(assignmentWindow))) {
            boolean restaurantOffer = donation.getAssignmentMode() == AssignmentMode.RESTAURANT_DELIVER;
            releaseReservation(donation, AVAILABLE, now);
            if (restaurantOffer) {
                donation.setAssignmentMode(AssignmentMode.RESTAURANT_DELIVER);
            }
            return true;
        }
        if (status != IN_TRANSIT && status != AWAITING_CONFIRMATION && status != ON_HOLD) {
            return false;
        }

        LocalDateTime pickup = donation.getOriginalPickupAt();
        Duration maximum = donation.getMaxDeliveryDuration();
        LocalDateTime awaitingSince = donation.getAwaitingConfirmationSince();
        boolean deliveryOverdue = pickup != null && maximum != null
                && now.isAfter(pickup.plus(maximum));
        boolean confirmationOverdue = status == AWAITING_CONFIRMATION && awaitingSince != null
                && !now.isBefore(awaitingSince.plus(CONFIRMATION_WINDOW));
        if (deliveryOverdue || confirmationOverdue || donation.isExpiredAt(now)) {
            changeStatus(donation, INCOMPLETE, now);
            return true;
        }
        return false;
    }

    private static void finishConfirmation(Donation donation, LocalDateTime now) {
        if (donation.getTransporterConfirmedAt() != null && donation.getOrganizationConfirmedAt() != null) {
            changeStatus(donation, DELIVERED, now);
        } else {
            donation.setAwaitingConfirmationSince(now);
            changeStatus(donation, AWAITING_CONFIRMATION, now);
        }
    }

    private static UUID transporterId(Donation donation) {
        return donation.getAssignmentMode() == AssignmentMode.RESTAURANT_DELIVER
                ? donation.getRestaurantId() : donation.getVolunteerId();
    }

    private static void requireActor(UUID actorId, UUID expectedId) {
        if (actorId == null || !actorId.equals(expectedId)) {
            throw new IllegalArgumentException("The actor is not assigned to this donation action.");
        }
    }

    private static void requireConfirmationState(Donation donation) {
        if (donation.getStatus() != AWAITING_CONFIRMATION) {
            requireStatus(donation, IN_TRANSIT);
        }
    }

    private static void requireStatus(Donation donation, DonationStatus expected) {
        if (donation.getStatus() != expected) {
            throw new IllegalStateException("This action requires donation status " + expected + ".");
        }
    }

    private static void changeStatus(Donation donation, DonationStatus status, LocalDateTime now) {
        donation.setStatus(status);
        donation.setUpdatedAt(now);
    }
}
