package com.foodrescue.common.communication;

import com.foodrescue.common.enums.DonationStatus;
import com.foodrescue.common.enums.IncidentType;

import java.io.Serializable;
import com.foodrescue.common.enums.StorageRequirement;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.UUID;
import java.util.List;

/** DEV-09 wire values. Actors always come from the server session. */
public final class IncidentMessages {
    private IncidentMessages() { }

    public record TransportReport(UUID donationId, String description) implements Serializable { }
    public record SafetyReport(UUID donationId, String problemType, String description) implements Serializable { }
    public record Point(double latitude, double longitude, String label, String street, String city,
                        String region, String postcode, String country) implements Serializable { }
    public record Interruption(UUID donationId, UUID expectedAttemptId, String description, Point point) implements Serializable { }
    public record Requirements(UUID handoverId, boolean needsColdChain) implements Serializable { }
    public record Assignment(UUID handoverId, UUID replacementId, boolean needsColdChain) implements Serializable { }
    /** Review, resolve and report-based block target an incident. Independent blocks target a donation. */
    public record BlockDecision(UUID donationId, long blockId, String reason) implements Serializable { }
    public enum CaseList { ACTIVE, BLOCKED }
    public record FoodLine(String name, int quantity) implements Serializable { }
    public record DonationChoice(UUID id, DonationStatus status, List<FoodLine> food,
                                 LocalDateTime pickup, UUID attemptId, StorageRequirement storage) implements Serializable { }
    public record PendingPickup(UUID handoverId, UUID donationId, String landmark,
                                boolean confirmed) implements Serializable { }
    public record Declarations(String handling, String packaging, String condition, String freshness)
            implements Serializable { }
    public record DonationReview(DonationChoice donation, UUID restaurantId, UUID organizationId,
                                 UUID volunteerId, LocalDateTime latestPickupAt, LocalDateTime expiresAt,
                                 Duration maxDeliveryDuration, LocalDateTime awaitingConfirmationSince,
                                 LocalDateTime transporterConfirmedAt, LocalDateTime organizationConfirmedAt,
                                 List<Report> reports, List<TransportDetails> transportation, List<Decision> history, Decision currentBlock,
                                 Declarations declarations)
            implements Serializable { }
    public record Explanation(UUID targetId, String reason) implements Serializable { }

    public record Report(UUID id, UUID donationId, UUID reporterId, IncidentType type,
                         String problemType, String description, LocalDateTime reportedAt) implements Serializable { }
    public record ReviewDetails(Report report, DonationStatus status, UUID organizationId, UUID volunteerId,
                                LocalDateTime originalPickupAt, LocalDateTime latestPickupAt,
                                LocalDateTime expiresAt, Duration maxDeliveryDuration,
                                LocalDateTime awaitingConfirmationSince, LocalDateTime transporterConfirmedAt,
                                LocalDateTime organizationConfirmedAt) implements Serializable { }
    public record Decision(long id, UUID donationId, UUID incidentId, UUID administratorId, String action,
                           DonationStatus previousStatus, DonationStatus resultingStatus, String reason,
                           LocalDateTime decidedAt) implements Serializable { }
    public record Handover(UUID id, UUID incidentId, UUID donationId, UUID outgoingId, UUID replacementId,
                           Point pickup, LocalDateTime createdAt, LocalDateTime offeredAt,
                           LocalDateTime assignedAt, LocalDateTime outgoingConfirmedAt,
                           LocalDateTime replacementConfirmedAt, Boolean needsColdChain, LocalDateTime offerWithdrawnAt,
                           boolean beforePickup, LocalDateTime withdrawnAt, UUID withdrawnBy) implements Serializable { }
    public record TransportDetails(Report report, DonationStatus status, Handover handover,
                                   UUID currentAttemptId) implements Serializable { }
    public record Candidate(UUID id, String name) implements Serializable { }
    public record Offer(UUID handoverId, UUID donationId, double weightKg, boolean needsColdChain,
                        LocalDateTime deadline, Point pickup, Point dropoff, List<FoodLine> food, boolean beforePickup) implements Serializable { }
    public record PickupDetails(UUID donationId, String outgoingName, String outgoingPhone, Point pickup,
                                Point dropoff, double weightKg, boolean needsColdChain,
                                Duration remaining) implements Serializable { }
}
