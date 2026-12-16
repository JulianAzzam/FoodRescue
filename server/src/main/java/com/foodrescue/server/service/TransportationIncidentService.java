package com.foodrescue.server.service;

import com.foodrescue.common.Donation;
import com.foodrescue.common.Admin;
import com.foodrescue.common.User;
import com.foodrescue.common.Incident;
import com.foodrescue.common.Location;
import com.foodrescue.common.TransportHandover;
import com.foodrescue.common.Volunteer;
import com.foodrescue.common.communication.IncidentMessages.Candidate;
import com.foodrescue.common.communication.IncidentMessages.PendingPickup;
import com.foodrescue.common.communication.IncidentMessages.FoodLine;
import com.foodrescue.common.enums.AccountStatus;
import com.foodrescue.common.enums.DonationStatus;
import com.foodrescue.common.enums.IncidentType;
import com.foodrescue.server.persistence.DatabaseAdapter;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;

public class TransportationIncidentService {

    private final DatabaseAdapter database;

    public TransportationIncidentService(DatabaseAdapter database) {
        this.database = Objects.requireNonNull(database);
    }

    public Incident reportTransportationIncident(UUID donationId, UUID reporterId,
                                                  String description, Location location, UUID expectedAttemptId) {
        return reportTransport(donationId, reporterId, description, false, location, expectedAttemptId);
    }

    public Incident reportDelay(UUID donationId, UUID reporterId, String description) {
        return reportTransport(donationId, reporterId, description, true, null, null);
    }

    private Incident reportTransport(UUID donationId, UUID reporterId, String description, boolean delayOnly,
                                     Location location, UUID expectedAttemptId) {
        if (donationId == null || reporterId == null) {
            throw new IllegalArgumentException("Missing identifiers.");
        }

        if (description == null || description.isBlank()) {
            throw new IllegalArgumentException("Description is required.");
        }

        return executeBeforeDeadline(entityManager -> {

            Donation donation = entityManager.find(
                    Donation.class,
                    donationId,
                    LockModeType.PESSIMISTIC_WRITE
            );

            if (donation == null) {
                throw new IllegalArgumentException("Donation not found.");
            }

            if (!reporterId.equals(donation.getVolunteerId())) {
                throw new IllegalArgumentException(
                        "Reporter is not the assigned volunteer."
                );
            }

            requireActive(entityManager, reporterId);
            boolean before = donation.getStatus() == DonationStatus.RESERVED
                    && donation.getOriginalPickupAt() == null && !delayOnly;
            if (!before && donation.getStatus() != DonationStatus.IN_TRANSIT) {
                throw new IllegalStateException("No active trip.");
            }
            if (!delayOnly && !Objects.equals(expectedAttemptId, donation.getTransportAttemptId())) {
                throw new IllegalStateException("Refresh the current assignment.");
            }
            LocalDateTime now = LocalDateTime.now();
            if (markOverdue(donation, now)) return null;
            Location pickup = before ? donation.getPickupLocation() : location;
            if (!delayOnly && ((before && location != null) || pickup == null
                    || !Double.isFinite(pickup.getLatitude()) || Math.abs(pickup.getLatitude()) > 90
                    || !Double.isFinite(pickup.getLongitude()) || Math.abs(pickup.getLongitude()) > 180)) {
                throw new IllegalArgumentException("Invalid pickup point.");
            }

            Incident incident = new Incident(
                    donationId,
                    reporterId,
                    delayOnly ? IncidentType.TRANSPORTATION_DELAY : IncidentType.TRANSPORTATION,
                    delayOnly ? "Transportation delay" : "Unable to continue transportation",
                    description.trim(),
                    now
            );

            entityManager.persist(incident);

            if (!delayOnly) {
                TransportHandover attempt = new TransportHandover(incident.getId(), donationId,
                        reporterId, pickup, now, before);
                entityManager.persist(attempt);
                donation.setTransportAttemptId(attempt.getId());
                if (before) donation.setVolunteerId(null);
                else donation.setStatus(DonationStatus.ON_HOLD);
            }
            donation.setUpdatedAt(now);

            return incident;
        });
    }

    public record HandoverInfo(UUID donationId, String outgoingName, String outgoingPhone,
                               Location pickup, Location dropoff, double weightKg,
                               boolean needsColdChain, Duration remaining) { }

    public List<UUID> offerReplacement(UUID handoverId, UUID organizationId, boolean needsColdChain) {
        return candidates(handoverId, organizationId, needsColdChain, true)
                .stream().map(Candidate::id).toList();
    }

    public List<Candidate> suitableReplacements(UUID handoverId, UUID organizationId, boolean needsColdChain) {
        return candidates(handoverId, organizationId, needsColdChain, false);
    }

    private List<Candidate> candidates(UUID handoverId, UUID organizationId, boolean needsColdChain,
                                       boolean publish) {
        return executeBeforeDeadline(em -> {
            TransportHandover h = lockHandover(em, handoverId);
            Donation d = heldDonation(em, h);
            requireOwner(d, organizationId);
            requireActive(em, organizationId);
            if (h.getReplacementVolunteerId() != null || (publish && h.getOfferedAt() != null)) {
                throw new IllegalStateException("Already offered or assigned.");
            }
            if (h.getNeedsColdChain() != null && h.getNeedsColdChain() != needsColdChain) {
                throw new IllegalArgumentException("Equipment requirement changed.");
            }
            double weight = d.totalWeightKg();
            if (weight <= 0 || !Double.isFinite(weight)) {
                throw new IllegalStateException("Donation weight unavailable.");
            }
            // OR-91 limits membership to direct assignments.
            List<Volunteer> pool = publish
                    ? em.createQuery("select v from Volunteer v where v.accountStatus = :accepted", Volunteer.class)
                            .setParameter("accepted", AccountStatus.ACCEPTED).getResultList()
                    : em.createQuery("""
                    select v from Organization o join o.volunteers v
                    where o.id = :owner
                    """, Volunteer.class).setParameter("owner", organizationId).getResultList();
            List<Candidate> recipients = pool.stream()
                    .filter(v -> eligible(em, h, v, weight, needsColdChain))
                    .map(v -> new Candidate(v.getId(), v.getName())).toList();
            LocalDateTime now = LocalDateTime.now();
            if (markOverdue(d, now)) {
                return null;
            }
            if (publish && !recipients.isEmpty()) {
                h.openOffer(needsColdChain, now);
            }
            return recipients;
        });
    }

    public record AvailableOffer(UUID handoverId, UUID donationId, double weightKg, boolean needsColdChain,
                                 LocalDateTime deadline, Location pickup, Location dropoff, List<FoodLine> food, boolean beforePickup) { }

    public List<PendingPickup> pendingPickups(UUID volunteerId) {
        return database.execute(em -> {
            Volunteer v = em.find(Volunteer.class, volunteerId);
            if (v == null || v.getAccountStatus() != AccountStatus.ACCEPTED) {
                throw new SecurityException("Accepted volunteer required.");
            }
            List<Object[]> rows = em.createQuery("""
                    select h, d from TransportHandover h, Donation d
                    where h.id = d.transportAttemptId and h.donationId = d.id and d.status = :held and d.volunteerId = h.outgoingVolunteerId
                    and h.replacementVolunteerId = :actor
                    and (h.outgoingConfirmedAt is null or h.replacementConfirmedAt is null)
                    """, Object[].class).setParameter("held", DonationStatus.ON_HOLD)
                    .setParameter("actor", volunteerId).getResultList();
            LocalDateTime now = LocalDateTime.now();
            // Recheck under the same locks as confirmation before releasing an overdue reservation.
            for (Object[] row : rows) {
                Donation d = (Donation) row[1];
                if (!overdue(d, now)) continue;
                TransportHandover h = (TransportHandover) row[0];
                em.refresh(h, LockModeType.PESSIMISTIC_WRITE);
                em.refresh(d, LockModeType.PESSIMISTIC_WRITE);
                if (h.getId().equals(d.getTransportAttemptId()) && d.getStatus() == DonationStatus.ON_HOLD && !h.isFullyConfirmed()
                        && volunteerId.equals(h.getReplacementVolunteerId())
                        && h.getOutgoingVolunteerId().equals(d.getVolunteerId())) {
                    markOverdue(d, now);
                }
            }
            return rows.stream().filter(row -> ((Donation) row[1]).getStatus() == DonationStatus.ON_HOLD
                            && !overdue((Donation) row[1], now))
                    .map(row -> (TransportHandover) row[0])
                    .map(h -> new PendingPickup(h.getId(), h.getDonationId(), h.getFoodLocation().getLabel(),
                            h.getReplacementConfirmedAt() != null)).toList();
        });
    }

    public List<AvailableOffer> availableOffers(UUID volunteerId) {
        return database.execute(em -> {
            Volunteer v = em.find(Volunteer.class, volunteerId);
            if (v == null || v.getAccountStatus() != AccountStatus.ACCEPTED) {
                throw new SecurityException("Accepted volunteer required.");
            }
            var rows = em.createQuery("""
                    select h, d from TransportHandover h, Donation d
                    where h.id = d.transportAttemptId and h.donationId = d.id
                    and ((d.status = :held and d.volunteerId = h.outgoingVolunteerId)
                      or (d.status = :reserved and h.beforePickup = true and d.volunteerId is null))
                    and h.offeredAt is not null and h.replacementVolunteerId is null
                    """, Object[].class).setParameter("held", DonationStatus.ON_HOLD)
                    .setParameter("reserved", DonationStatus.RESERVED).getResultList();
            List<AvailableOffer> offers = new java.util.ArrayList<>();
            LocalDateTime now = LocalDateTime.now();
            for (Object[] row : rows) {
                TransportHandover h = (TransportHandover) row[0];
                Donation d = (Donation) row[1];
                double weight = d.totalWeightKg();
                if (!overdue(d, now)
                        && eligible(em, h, v, weight, h.getNeedsColdChain())) {
                    offers.add(new AvailableOffer(h.getId(), d.getId(), weight, h.getNeedsColdChain(),
                            deadline(d), h.getFoodLocation(), d.getDropoffLocation(), FoodSafetyService.choice(d).food(), h.isBeforePickup()));
                }
            }
            return offers;
        });
    }

    public record TransportRecord(Incident incident, DonationStatus status, TransportHandover handover,
                                  UUID currentAttemptId) { }

    public List<TransportRecord> transportationIncidents(UUID donationId, UUID actorId) {
        return database.execute(em -> {
            Donation d = em.find(Donation.class, donationId);
            User actor = actorId == null ? null : em.find(User.class, actorId);
            if (d == null || actor == null || actor.getAccountStatus() != AccountStatus.ACCEPTED
                    || (!actorId.equals(d.getOrganizationId())
                    && !actorId.equals(d.getVolunteerId())
                    && !(actor instanceof Admin))) {
                throw new SecurityException("Donation access denied.");
            }
            return history(em, d, actorId);
        });
    }

    static List<TransportRecord> history(EntityManager em, Donation d, UUID actorId) {
        return em.createQuery("""
                select i, h from Incident i left join TransportHandover h on h.incidentId = i.id
                where i.donationId = :id and i.type in :types
                order by i.reportedAt desc, h.createdAt desc, h.withdrawnAt asc nulls first
                """, Object[].class).setParameter("id", d.getId())
                .setParameter("types", List.of(IncidentType.TRANSPORTATION, IncidentType.TRANSPORTATION_DELAY))
                .getResultList().stream()
                .filter(row -> !actorId.equals(d.getVolunteerId())
                        || actorId.equals(((Incident) row[0]).getReporterId()))
                .map(row -> new TransportRecord((Incident) row[0], d.getStatus(), (TransportHandover) row[1],
                        d.getTransportAttemptId()))
                .toList();

    }

    public TransportHandover withdrawReplacement(UUID attemptId, UUID organizationId) {
        return executeBeforeDeadline(em -> {
            TransportHandover old = lockHandover(em, attemptId);
            Donation d = heldDonation(em, old);
            requireOwner(d, organizationId);
            requireActive(em, organizationId);
            LocalDateTime now = LocalDateTime.now();
            if (markOverdue(d, now)) return null;
            TransportHandover next = old.withdraw(organizationId, now);
            em.persist(next);
            d.setTransportAttemptId(next.getId());
            d.setUpdatedAt(now);
            return next;
        });
    }

    public TransportHandover assignReplacement(UUID handoverId, UUID organizationId,
                                                UUID volunteerId, boolean needsColdChain) {
        return selectReplacement(handoverId, organizationId, volunteerId, needsColdChain);
    }

    public TransportHandover acceptReplacement(UUID handoverId, UUID volunteerId) {
        return selectReplacement(handoverId, null, volunteerId, null);
    }

    private TransportHandover selectReplacement(UUID handoverId, UUID organizationId,
                                                 UUID volunteerId, Boolean directColdChain) {
        if (volunteerId == null) {
            throw new IllegalArgumentException("Volunteer required.");
        }
        return executeBeforeDeadline(em -> {
            TransportHandover h = lockHandover(em, handoverId);
            Donation d = heldDonation(em, h);
            if (h.getReplacementVolunteerId() != null) {
                throw new IllegalStateException("Already assigned.");
            }
            boolean direct = directColdChain != null;
            if (direct) {
                requireOwner(d, organizationId);
            } else if (h.getOfferedAt() == null || h.getNeedsColdChain() == null) {
                throw new IllegalStateException("No open offer.");
            }
            // Serialize selections across different donations before reading availability.
            Volunteer v = em.find(Volunteer.class, volunteerId, LockModeType.PESSIMISTIC_WRITE);
            if (direct) requireActive(em, organizationId);
            boolean cold = direct ? directColdChain : h.getNeedsColdChain();
            if ((h.getNeedsColdChain() != null && h.getNeedsColdChain() != cold)
                    || !eligible(em, h, v, d.totalWeightKg(), cold)
                    || (direct && !member(em, d, volunteerId))) {
                throw new IllegalArgumentException("Ineligible replacement.");
            }
            LocalDateTime now = LocalDateTime.now();
            if (markOverdue(d, now)) {
                return null;
            }
            if (direct) {
                h.assignDirectly(volunteerId, cold, now);
            } else {
                h.assignReplacement(volunteerId, now);
            }
            if (h.isBeforePickup()) {
                d.setVolunteerId(volunteerId);
                d.setUpdatedAt(now);
            }
            return h;
        });
    }

    private boolean member(EntityManager em, Donation d, UUID volunteerId) {
        return em.createQuery("""
                select count(v) from Organization o join o.volunteers v
                where o.id = :owner and v.id = :id
                """, Long.class).setParameter("owner", d.getOrganizationId())
                .setParameter("id", volunteerId).getSingleResult() > 0;
    }

    private boolean eligible(EntityManager em, TransportHandover h, Volunteer v, double weight, boolean cold) {
        if (v == null || v.getId().equals(h.getOutgoingVolunteerId())
                || v.getAccountStatus() != AccountStatus.ACCEPTED
                || v.getVehicle() == null || !v.getVehicle().canCarry(weight, cold)) {
            return false;
        }
        return em.createQuery("""
                select count(d) from Donation d
                where (d.volunteerId = :id and d.status in :active)
                   or (d.status in :held and exists (
                       select h.id from TransportHandover h
                       where h.id = d.transportAttemptId and h.id <> :attempt and h.replacementVolunteerId = :id
                       and (h.outgoingConfirmedAt is null or h.replacementConfirmedAt is null)))
                """, Long.class)
                .setParameter("id", v.getId()).setParameter("attempt", h.getId())
                .setParameter("active", List.of(DonationStatus.PENDING_ASSIGNMENT, DonationStatus.RESERVED,
                        DonationStatus.IN_TRANSIT, DonationStatus.ON_HOLD, DonationStatus.AWAITING_CONFIRMATION,
                        DonationStatus.BLOCKED))
                .setParameter("held", List.of(DonationStatus.ON_HOLD, DonationStatus.BLOCKED))
                .getSingleResult() == 0;
    }

    public HandoverInfo getHandoverInfo(UUID handoverId, UUID volunteerId) {
        return executeBeforeDeadline(em -> {
            TransportHandover h = lockHandover(em, handoverId);
            if (volunteerId == null || !volunteerId.equals(h.getReplacementVolunteerId())) {
                throw new IllegalArgumentException("Only the selected replacement may view details.");
            }
            Donation d = heldDonation(em, h);
            requireActive(em, volunteerId);
            LocalDateTime now = LocalDateTime.now();
            if (markOverdue(d, now)) {
                return null;
            }
            Volunteer outgoing = d.getVolunteer();
            return new HandoverInfo(d.getId(), outgoing.getName(), outgoing.getPhoneNumber(),
                    h.getFoodLocation(), d.getDropoffLocation(), d.totalWeightKg(),
                    h.getNeedsColdChain(), Duration.between(now, deadline(d)));
        });
    }

    public DonationStatus confirmHandover(UUID handoverId, UUID volunteerId) {
        return database.execute(em -> {
            TransportHandover h = lockHandover(em, handoverId);
            Donation d = heldDonation(em, h);
            if (volunteerId == null || (!volunteerId.equals(h.getOutgoingVolunteerId())
                    && !volunteerId.equals(h.getReplacementVolunteerId()))) {
                throw new IllegalArgumentException("Not a handover participant.");
            }
            UUID replacement = h.getReplacementVolunteerId();
            if (replacement == null || h.isBeforePickup()) throw new IllegalStateException("No physical transfer.");
            Volunteer selected = em.find(Volunteer.class, replacement, LockModeType.PESSIMISTIC_WRITE);
            requireActive(em, volunteerId);
            LocalDateTime now = LocalDateTime.now();
            if (!markOverdue(d, now)) {
                h.confirmHandover(volunteerId, now);
                if (h.isFullyConfirmed()) {
                    boolean direct = h.getOfferedAt() == null || h.getOfferWithdrawnAt() != null;
                    if (!eligible(em, h, selected, d.totalWeightKg(), h.getNeedsColdChain())
                            || (direct && !member(em, d, replacement))) {
                        throw new IllegalStateException("Replacement no longer eligible.");
                    }
                    now = LocalDateTime.now();
                    if (markOverdue(d, now)) return d.getStatus();
                    d.setVolunteerId(replacement);
                    d.setStatus(DonationStatus.IN_TRANSIT);
                    d.setUpdatedAt(now);
                }
            }
            return d.getStatus();
        });
    }

    private TransportHandover lockHandover(EntityManager em, UUID id) {
        TransportHandover h = id == null ? null :
                em.find(TransportHandover.class, id, LockModeType.PESSIMISTIC_WRITE);
        if (h == null) {
            throw new IllegalArgumentException("Handover not found.");
        }
        return h;
    }

    private Donation heldDonation(EntityManager em, TransportHandover h) {
        Donation d = em.find(Donation.class, h.getDonationId(), LockModeType.PESSIMISTIC_WRITE);
        if (d == null || !h.getId().equals(d.getTransportAttemptId()) || h.getWithdrawnAt() != null
                || h.isFullyConfirmed() || (h.isBeforePickup()
                ? d.getStatus() != DonationStatus.RESERVED || d.getVolunteerId() != null || d.getOriginalPickupAt() != null
                : d.getStatus() != DonationStatus.ON_HOLD || !h.getOutgoingVolunteerId().equals(d.getVolunteerId()))) {
            throw new IllegalStateException("No active handover for this donation.");
        }
        return d;
    }

    private void requireActive(EntityManager em, UUID actorId) {
        User actor = em.find(User.class, actorId);
        if (actor == null || actor.getAccountStatus() != AccountStatus.ACCEPTED) {
            throw new SecurityException("Accepted account required.");
        }
    }

    private void requireOwner(Donation d, UUID organizationId) {
        if (organizationId == null || !organizationId.equals(d.getOrganizationId())) {
            throw new IllegalArgumentException("Receiving organization required.");
        }
    }

    private LocalDateTime deadline(Donation d) {
        if (d.getStatus() == DonationStatus.RESERVED && d.getOriginalPickupAt() == null) {
            return earlier(d.getLatestPickupAt(), d.getExpiresAt());
        }
        if (d.getOriginalPickupAt() == null || d.getMaxDeliveryDuration() == null
                || !d.getMaxDeliveryDuration().isPositive()) {
            throw new IllegalStateException("Invalid delivery timing.");
        }
        return earlier(d.getOriginalPickupAt().plus(d.getMaxDeliveryDuration()), d.getExpiresAt());
    }

    private LocalDateTime earlier(LocalDateTime limit, LocalDateTime expiry) {
        if (limit == null && expiry == null) throw new IllegalStateException("Missing pickup deadline.");
        return limit == null || (expiry != null && expiry.isBefore(limit)) ? expiry : limit;
    }

    private boolean overdue(Donation d, LocalDateTime now) {
        return now.isAfter(deadline(d)) || (d.getExpiresAt() != null && !now.isBefore(d.getExpiresAt()));
    }

    private boolean markOverdue(Donation d, LocalDateTime now) {
        if (overdue(d, now)) {
            d.setStatus(d.getOriginalPickupAt() == null ? DonationStatus.EXPIRED : DonationStatus.INCOMPLETE);
            d.setUpdatedAt(now);
            return true;
        }
        return false;
    }

    // A null result signals an overdue trip. Commit INCOMPLETE before rejecting the request.
    private <T> T executeBeforeDeadline(Function<EntityManager, T> operation) {
        T result = database.execute(operation);
        if (result == null) {
            throw new IllegalStateException("Pickup or delivery deadline exceeded.");
        }
        return result;
    }
}
