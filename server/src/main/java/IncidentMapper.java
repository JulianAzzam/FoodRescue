import com.foodrescue.common.*;
import com.foodrescue.common.communication.IncidentMessages.*;
import com.foodrescue.server.service.FoodSafetyService.IncidentDetails;
import com.foodrescue.server.service.TransportationIncidentService.HandoverInfo;
import com.foodrescue.server.service.TransportationIncidentService.TransportRecord;

final class IncidentMapper {
    private IncidentMapper() { }

    static Location location(Point p) {
        if (p == null || !Double.isFinite(p.latitude()) || Math.abs(p.latitude()) > 90
                || !Double.isFinite(p.longitude()) || Math.abs(p.longitude()) > 180) {
            throw new IllegalArgumentException("Invalid coordinates.");
        }
        return new Location(p.latitude(), p.longitude(),
                new Address(p.street(), p.city(), p.region(), p.postcode(), p.country()), p.label());
    }

    private static Point point(Location l) {
        if (l == null) {
            return null;
        }
        Address a = l.getAddress();
        return new Point(l.getLatitude(), l.getLongitude(), l.getLabel(),
                a == null ? null : a.getStreet(), a == null ? null : a.getCity(),
                a == null ? null : a.getStateOrRegion(), a == null ? null : a.getPostalCode(),
                a == null ? null : a.getCountry());
    }

    static Report report(Incident i) {
        return new Report(i.getId(), i.getDonationId(), i.getReporterId(), i.getType(),
                i.getProblemType(), i.getDescription(), i.getReportedAt());
    }

    static ReviewDetails details(IncidentDetails d) {
        return new ReviewDetails(report(d.report()), d.status(), d.organizationId(), d.volunteerId(),
                d.originalPickupAt(), d.latestPickupAt(), d.expiresAt(), d.maxDeliveryDuration(),
                d.awaitingConfirmationSince(), d.transporterConfirmedAt(), d.organizationConfirmedAt());
    }

    static DonationReview review(com.foodrescue.server.service.FoodSafetyService.CaseDetails review) {
        IncidentDetails d = review.details();
        return new DonationReview(review.choice(), review.restaurantId(), d.organizationId(), d.volunteerId(),
                d.latestPickupAt(), d.expiresAt(), d.maxDeliveryDuration(), d.awaitingConfirmationSince(),
                d.transporterConfirmedAt(), d.organizationConfirmedAt(),
                review.reports().stream().map(IncidentMapper::report).toList(),
                review.transportation().stream().map(IncidentMapper::transport).toList(),
                review.history().stream().map(IncidentMapper::decision).toList(),
                review.currentBlock() == null ? null : decision(review.currentBlock()), review.declarations());
    }

    static Offer offer(com.foodrescue.server.service.TransportationIncidentService.AvailableOffer o) {
        return new Offer(o.handoverId(), o.donationId(), o.weightKg(), o.needsColdChain(), o.deadline(),
                point(o.pickup()), point(o.dropoff()), o.food(), o.beforePickup());
    }

    static Decision decision(AdministrativeDecision d) {
        return new Decision(d.getId(), d.getDonationId(), d.getIncidentId(), d.getAdministratorId(),
                d.getAction().name(), d.getPreviousStatus(), d.getResultingStatus(), d.getReason(), d.getDecidedAt());
    }

    static Handover handover(TransportHandover h) {
        return new Handover(h.getId(), h.getIncidentId(), h.getDonationId(), h.getOutgoingVolunteerId(),
                h.getReplacementVolunteerId(), point(h.getFoodLocation()), h.getCreatedAt(), h.getOfferedAt(),
                h.getReplacementAssignedAt(), h.getOutgoingConfirmedAt(), h.getReplacementConfirmedAt(),
                h.getNeedsColdChain(), h.getOfferWithdrawnAt(), h.isBeforePickup(), h.getWithdrawnAt(), h.getWithdrawnBy());
    }

    static TransportDetails transport(TransportRecord t) {
        return new TransportDetails(report(t.incident()), t.status(),
                t.handover() == null ? null : handover(t.handover()), t.currentAttemptId());
    }

    static PickupDetails pickup(HandoverInfo i) {
        return new PickupDetails(i.donationId(), i.outgoingName(), i.outgoingPhone(), point(i.pickup()),
                point(i.dropoff()), i.weightKg(), i.needsColdChain(), i.remaining());
    }
}
