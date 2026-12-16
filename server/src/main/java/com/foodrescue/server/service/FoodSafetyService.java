package com.foodrescue.server.service;

import com.foodrescue.common.*;
import com.foodrescue.common.AdministrativeDecision.Action;
import com.foodrescue.common.enums.AccountStatus;
import com.foodrescue.common.communication.IncidentMessages.CaseList;
import com.foodrescue.common.communication.IncidentMessages.DonationChoice;
import com.foodrescue.common.communication.IncidentMessages.FoodLine;
import com.foodrescue.common.enums.DonationStatus;
import com.foodrescue.common.enums.IncidentType;
import com.foodrescue.server.persistence.DatabaseAdapter;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;

import java.time.Clock;
import java.time.LocalDateTime;
import com.foodrescue.common.enums.AssignmentMode;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import static com.foodrescue.common.enums.DonationStatus.*;

/** DEV-04 must supply the actor ID from the authenticated session. */
public class FoodSafetyService {
    private final DatabaseAdapter database;

    private final Clock clock;

    public FoodSafetyService(DatabaseAdapter database) {
        this(database, Clock.systemDefaultZone());
    }

    public FoodSafetyService(DatabaseAdapter database, Clock clock) {
        this.clock = Objects.requireNonNull(clock);
        this.database = Objects.requireNonNull(database);
    }

    public record IncidentDetails(Incident report, DonationStatus status, UUID organizationId,
                                  UUID volunteerId, LocalDateTime originalPickupAt,
                                  LocalDateTime latestPickupAt, LocalDateTime expiresAt,
                                  java.time.Duration maxDeliveryDuration, LocalDateTime awaitingConfirmationSince,
                                  LocalDateTime transporterConfirmedAt, LocalDateTime organizationConfirmedAt) { }

    private static final List<DonationStatus> ACTIVE = List.of(
            AVAILABLE, PENDING_ASSIGNMENT, RESERVED, IN_TRANSIT, AWAITING_CONFIRMATION);

    static DonationChoice choice(Donation d) {
        return new DonationChoice(d.getId(), d.getStatus(), d.getItems().stream()
                .map(i -> new FoodLine(i.getName(), i.getQuantity())).toList(), d.getOriginalPickupAt(), d.getTransportAttemptId());
    }

    // SUC-21 permits reports from past carriers. Selection alone does not establish custody.
    private static final String PARTICIPANT = """
            (d.volunteerId = :actor or d.organizationId = :actor or exists (
                select h.id from TransportHandover h where h.donationId = d.id
                and (h.outgoingVolunteerId = :actor or (h.replacementVolunteerId = :actor
                    and (h.beforePickup = true or (h.outgoingConfirmedAt is not null
                        and h.replacementConfirmedAt is not null))))))
            """;

    public List<DonationChoice> myDonations(UUID actorId) {
        return database.execute(em -> {
            User user = accepted(em, actorId);
            if (!(user instanceof Organization || user instanceof Volunteer)) {
                throw new SecurityException("Volunteer or organization required.");
            }
            return em.createQuery("""
                    select d from Donation d where
                    """ + PARTICIPANT + """
                    order by d.updatedAt desc, d.id
                    """, Donation.class).setParameter("actor", actorId).getResultList().stream()
                    .map(FoodSafetyService::choice).toList();
        });
    }

    public List<DonationChoice> adminDonations(UUID adminId, CaseList filter) {
        return database.execute(em -> {
            requireAdmin(em, adminId);
            return em.createQuery("""
                    select d from Donation d where d.status in :states order by d.updatedAt desc, d.id
                    """, Donation.class).setParameter("states", filter == CaseList.BLOCKED ? List.of(BLOCKED) : ACTIVE)
                    .getResultList().stream().map(FoodSafetyService::choice).toList();
        });
    }

    public record CaseDetails(DonationChoice choice, UUID restaurantId, IncidentDetails details,
                              List<Incident> reports, List<TransportationIncidentService.TransportRecord> transportation,
                              List<AdministrativeDecision> history,
                              AdministrativeDecision currentBlock) { }

    public CaseDetails inspectDonation(UUID donationId, UUID adminId) {
        return database.execute(em -> {
            requireAdmin(em, adminId);
            Donation d = donation(em, donationId);
            List<Incident> reports = em.createQuery("""
                    select i from Incident i where i.donationId = :id and i.type = :type
                    order by i.reportedAt desc, i.id
                    """, Incident.class).setParameter("id", donationId).setParameter("type", IncidentType.FOOD_SAFETY)
                    .setLockMode(LockModeType.PESSIMISTIC_READ).getResultList();
            List<AdministrativeDecision> history = history(em, donationId);
            AdministrativeDecision current = d.getStatus() == BLOCKED
                    ? history.reversed().stream().filter(a -> a.getAction() == Action.BLOCK).findFirst().orElse(null)
                    : null;
            return new CaseDetails(choice(d), d.getRestaurantId(), details(d, null), reports,
                    TransportationIncidentService.history(em, d, adminId), history, current);
        });
    }

    public Incident reportFoodSafetyIncident(UUID donationId, UUID reporterId,
                                             String problemType, String description) {
        requireText(problemType);
        requireText(description);
        Incident report = database.execute(em -> {
            Donation d = donation(em, donationId);
            User actor = accepted(em, reporterId);
            if (!(actor instanceof Volunteer && em.createQuery(
                    "select count(d) from Donation d where d.id = :id and " + PARTICIPANT, Long.class)
                    .setParameter("id", donationId).setParameter("actor", reporterId).getSingleResult() > 0)
                    && !(actor instanceof Organization && reporterId.equals(d.getOrganizationId()))) {
                throw new SecurityException("Reporter is not assigned to this donation.");
            }
            Incident incident = new Incident(donationId, reporterId, IncidentType.FOOD_SAFETY,
                    problemType.strip(), description.strip(), LocalDateTime.now(clock));
            em.persist(incident);
            return incident;
        });
        // DEV-08: publish the committed report ID to administrators here.
        return report;
    }

    public List<Incident> getIncidents(UUID adminId) {
        return database.execute(em -> {
            requireAdmin(em, adminId);
            return em.createQuery("""
                    select i from Incident i where i.type = :type order by i.reportedAt desc, i.id
                    """, Incident.class).setParameter("type", IncidentType.FOOD_SAFETY).getResultList();
        });
    }

    public IncidentDetails getIncident(UUID incidentId, UUID adminId) {
        return database.execute(em -> {
            requireAdmin(em, adminId);
            Incident i = incident(em, incidentId);
            Donation d = donation(em, i.getDonationId());
            return details(d, i);
        });
    }

    private IncidentDetails details(Donation d, Incident i) {
        return new IncidentDetails(i, d.getStatus(), d.getOrganizationId(), d.getVolunteerId(),
                    d.getOriginalPickupAt(), d.getLatestPickupAt(), d.getExpiresAt(), d.getMaxDeliveryDuration(),
                    d.getAwaitingConfirmationSince(), d.getTransporterConfirmedAt(), d.getOrganizationConfirmedAt());
    }

    public List<AdministrativeDecision> getDecisionHistory(UUID donationId, UUID adminId) {
        return database.execute(em -> {
            requireAdmin(em, adminId);
            donation(em, donationId);
            return history(em, donationId);
        });
    }

    private List<AdministrativeDecision> history(EntityManager em, UUID donationId) {
        return em.createQuery("""
                select a from AdministrativeDecision a where a.donationId = :id order by a.id
                """, AdministrativeDecision.class).setParameter("id", donationId)
                .setLockMode(LockModeType.PESSIMISTIC_READ).getResultList();
    }

    public AdministrativeDecision reviewIncident(UUID incidentId, UUID adminId, String notes) {
        return decideIncident(incidentId, adminId, Action.REVIEW, notes);
    }

    public AdministrativeDecision resolveIncident(UUID incidentId, UUID adminId, String resolution) {
        return decideIncident(incidentId, adminId, Action.RESOLVE, resolution);
    }

    /** The report determines the target donation, so an unrelated report cannot authorize a block. */
    public AdministrativeDecision blockDonation(UUID incidentId, UUID adminId, String reason) {
        return decideIncident(incidentId, adminId, Action.BLOCK, reason);
    }

    public AdministrativeDecision blockByDonation(UUID donationId, UUID adminId, String reason) {
        requireText(reason);
        return database.execute(em -> {
            requireAdmin(em, adminId);
            return block(em, donation(em, donationId), null, adminId, reason);
        });
    }

    private AdministrativeDecision block(EntityManager em, Donation d, UUID incidentId, UUID adminId, String reason) {
        if (!ACTIVE.contains(d.getStatus())) {
            throw new IllegalStateException("Only active donations can be blocked.");
        }
        return recordDecision(em, d, incidentId, adminId, Action.BLOCK, BLOCKED, reason, LocalDateTime.now(clock));
    }

    private AdministrativeDecision decideIncident(UUID incidentId, UUID adminId, Action action, String reason) {
        requireText(reason);
        return database.execute(em -> {
            requireAdmin(em, adminId);
            Incident report = incident(em, incidentId);
            Donation d = donation(em, report.getDonationId());
            if (action == Action.BLOCK) {
                return block(em, d, incidentId, adminId, reason);
            }
            return recordDecision(em, d, incidentId, adminId, action, d.getStatus(), reason, LocalDateTime.now(clock));
        });
    }

    public AdministrativeDecision unblockDonation(UUID donationId, UUID adminId, long blockId, String reason) {
        return manageBlock(donationId, adminId, blockId, Action.UNBLOCK, reason);
    }

    public AdministrativeDecision permanentlyCloseDonation(UUID donationId, UUID adminId, long blockId, String reason) {
        return manageBlock(donationId, adminId, blockId, Action.PERMANENTLY_CLOSE, reason);
    }

    private AdministrativeDecision manageBlock(UUID donationId, UUID adminId, long blockId, Action action, String reason) {
        requireText(reason);
        return database.execute(em -> {
            requireAdmin(em, adminId);
            Donation d = donation(em, donationId);
            if (d.getStatus() != BLOCKED) {
                throw new IllegalStateException("Donation is not blocked.");
            }
            AdministrativeDecision block = em.createQuery("""
                    select a from AdministrativeDecision a
                    where a.donationId = :id and a.action = :action order by a.id desc
                    """, AdministrativeDecision.class)
                    .setParameter("id", donationId).setParameter("action", Action.BLOCK)
                    .setLockMode(LockModeType.PESSIMISTIC_WRITE).setMaxResults(1)
                    .getResultStream().findFirst()
                    .orElseThrow(() -> new IllegalStateException("Missing block history."));
            if (block.getId() != blockId) {
                throw new IllegalStateException("The block changed. Refresh and review the current decision.");
            }
            LocalDateTime now = LocalDateTime.now(clock);
            DonationStatus result = action == Action.PERMANENTLY_CLOSE ? PERMANENTLY_CLOSED
                    : restoredStatus(d, block.getPreviousStatus(), now);
            return recordDecision(em, d, block.getIncidentId(), adminId, action, result, reason, now);
        });
    }

    private DonationStatus restoredStatus(Donation d, DonationStatus previous, LocalDateTime now) {
        boolean expired = d.getExpiresAt() != null && !now.isBefore(d.getExpiresAt());
        boolean transporting = previous == IN_TRANSIT || previous == ON_HOLD || previous == AWAITING_CONFIRMATION;
        if (d.getOriginalPickupAt() == null) {
            if (transporting) {
                throw new IllegalStateException("Missing original pickup time.");
            }
            if (expired || (d.getLatestPickupAt() != null && now.isAfter(d.getLatestPickupAt()))) {
                return EXPIRED;
            }
            // Mirror DEV-07 advanceDeadlines only at restoration, within the block transaction.
            if (previous == PENDING_ASSIGNMENT && d.getAssignmentRequestedAt() != null) {
                boolean restaurant = d.getAssignmentMode() == AssignmentMode.RESTAURANT_DELIVER;
                if (!now.isBefore(d.getAssignmentRequestedAt().plusMinutes(restaurant ? 8 : 9))) {
                    d.setOrganizationId(null);
                    d.setVolunteerId(null);
                    d.setAssignmentRequestedAt(null);
                    d.setDropoffLocation(null);
                    if (!restaurant) d.setAssignmentMode(null);
                    return AVAILABLE;
                }
            }
            return previous;
        }
        if (!transporting || d.getMaxDeliveryDuration() == null || !d.getMaxDeliveryDuration().isPositive()) {
            throw new IllegalStateException("Inconsistent transportation history.");
        }
        LocalDateTime deadline = d.getOriginalPickupAt().plus(d.getMaxDeliveryDuration());
        if (d.getTransporterConfirmedAt() != null && d.getOrganizationConfirmedAt() != null) {
            return d.getTransporterConfirmedAt().isAfter(deadline)
                    || d.getOrganizationConfirmedAt().isAfter(deadline) ? INCOMPLETE : DELIVERED;
        }
        // LC-08-S1: arrival and the reminder window never extend the pickup clock.
        boolean confirmationWindowElapsed = previous == AWAITING_CONFIRMATION
                && d.getAwaitingConfirmationSince() != null
                && !now.isBefore(d.getAwaitingConfirmationSince().plusMinutes(15));
        return expired || confirmationWindowElapsed || now.isAfter(deadline) ? INCOMPLETE : previous;
    }

    private AdministrativeDecision recordDecision(EntityManager em, Donation d, UUID incidentId,
            UUID adminId, Action action, DonationStatus result, String reason, LocalDateTime now) {
        AdministrativeDecision entry = new AdministrativeDecision(d.getId(), incidentId, adminId,
                action, d.getStatus(), result, reason.strip(), now);
        if (d.getStatus() != result) {
            d.setStatus(result);
            d.setUpdatedAt(now);
        }
        em.persist(entry);
        return entry;
    }

    private Donation donation(EntityManager em, UUID id) {
        Donation d = id == null ? null : em.find(Donation.class, id, LockModeType.PESSIMISTIC_WRITE);
        if (d == null) {
            throw new IllegalArgumentException("Donation not found.");
        }
        return d;
    }

    private Incident incident(EntityManager em, UUID id) {
        Incident i = id == null ? null : em.find(Incident.class, id);
        if (i == null || i.getType() != IncidentType.FOOD_SAFETY) {
            throw new IllegalArgumentException("Food safety report not found.");
        }
        return i;
    }

    private User accepted(EntityManager em, UUID id) {
        User actor = id == null ? null : em.find(User.class, id);
        if (actor == null || actor.getAccountStatus() != AccountStatus.ACCEPTED) {
            throw new SecurityException("Accepted account required.");
        }
        return actor;
    }

    private void requireAdmin(EntityManager em, UUID id) {
        if (!(accepted(em, id) instanceof Admin)) {
            throw new SecurityException("Administrator required.");
        }
    }

    private void requireText(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Nonempty text required.");
        }
    }
}
