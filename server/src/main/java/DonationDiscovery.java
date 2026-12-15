import com.foodrescue.common.*;
import com.foodrescue.common.communication.DonationSearch;
import com.foodrescue.common.communication.DonationSummary;
import com.foodrescue.common.enums.AccountStatus;
import com.foodrescue.common.enums.DonationStatus;
import jakarta.persistence.EntityManager;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.TreeSet;

/** Evaluates a search within one transaction, using one time for all deadlines. */
final class DonationDiscovery {
    private DonationDiscovery() { }

    static List<Donation> available(EntityManager em, LocalDateTime now) {
        return em.createQuery("""
                select distinct d from Donation d join fetch d.items
                where d.status = :available and d.latestPickupAt >= :now and d.expiresAt > :now
                  and d.organizationId is null and d.originalPickupAt is null
                order by d.latestPickupAt, d.id
                """, Donation.class)
                .setParameter("available", DonationStatus.AVAILABLE)
                .setParameter("now", now)
                .getResultList();
    }

    static List<DonationSummary> search(EntityManager em, DonationSearch search, LocalDateTime now) {
        Organization org = em.find(Organization.class, search.organizationId());
        if (org == null || org.getAccountStatus() != AccountStatus.ACCEPTED) {
            throw new IllegalArgumentException("An approved organization is required");
        }
        return available(em, now).stream()
                .map(d -> summarize(org, d))
                .filter(row -> search.mode() == DonationSearch.Mode.ALL || row.matches())
                .filter(row -> accepts(search, row))
                .sorted(order(search))
                .toList();
    }

    private static DonationSummary summarize(Organization org, Donation donation) {
        Location pickup = donation.getPickupLocation();
        Location origin = org.getLocation();
        Double distance = origin != null && origin.hasValidCoordinates()
                && pickup != null && pickup.hasValidCoordinates() ? origin.distanceTo(pickup) : null;

        List<String> restrictions = new ArrayList<>();
        List<String> preferences = new ArrayList<>();
        OrganizationPreferences profile = org.getPreferences();
        if (profile == null) {
            restrictions.add("Organization dietary settings unavailable");
        } else {
            restrictions.addAll(profile.dietaryRestrictions(donation));
            preferences.addAll(profile.preferenceMismatches(donation));
            if (!profile.withinServiceArea(distance)) {
                preferences.add(distance == null ? "Pickup distance unknown" : "Outside service area");
            }
        }
        if (org.getStorage() == null) restrictions.add("Storage information unavailable");
        else restrictions.addAll(org.getStorage().storageRestrictions(donation));

        var categories = new TreeSet<String>(String.CASE_INSENSITIVE_ORDER);
        long quantity = 0;
        for (DonationItem item : donation.getItems()) {
            quantity += item.getQuantity();
            String category = item.getCategory();
            if (category != null && !category.isBlank()) categories.add(category.strip());
        }
        return new DonationSummary(donation.getId(), pickup == null ? null : pickup.getLabel(), distance,
                List.copyOf(categories), quantity, donation.totalWeightKg(), donation.getLatestPickupAt(),
                donation.getExpiresAt(), restrictions, preferences);
    }

    private static boolean accepts(DonationSearch search, DonationSummary row) {
        return (search.category() == null || row.categories().stream().anyMatch(search.category()::equalsIgnoreCase))
                && (search.maxDistanceKm() == null || (row.distanceKm() != null && row.distanceKm() <= search.maxDistanceKm()))
                && (search.minQuantity() == null || row.quantity() >= search.minQuantity())
                && (search.maxQuantity() == null || row.quantity() <= search.maxQuantity())
                && (search.pickupDeadlineFrom() == null || !row.latestPickupAt().isBefore(search.pickupDeadlineFrom()))
                && (search.pickupDeadlineTo() == null || !row.latestPickupAt().isAfter(search.pickupDeadlineTo()));
    }

    private static Comparator<DonationSummary> order(DonationSearch search) {
        Comparator<DonationSummary> comparator = switch (search.sort()) {
            case LATEST_PICKUP -> Comparator.comparing(DonationSummary::latestPickupAt);
            case QUANTITY -> Comparator.comparingLong(DonationSummary::quantity);
            case CATEGORY -> Comparator.comparing(row -> String.join(", ", row.categories()), String.CASE_INSENSITIVE_ORDER);
            case DISTANCE -> Comparator.comparing(DonationSummary::distanceKm,
                    Comparator.nullsLast(Comparator.naturalOrder()));
        };
        if (search.descending()) {
            comparator = search.sort() == DonationSearch.Sort.DISTANCE
                    ? Comparator.comparing(DonationSummary::distanceKm, Comparator.nullsLast(Comparator.reverseOrder()))
                    : comparator.reversed();
        }
        return comparator.thenComparing(DonationSummary::donationId);
    }
}
