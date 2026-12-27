import com.foodrescue.common.*;
import com.foodrescue.common.communication.DonationSearch;
import com.foodrescue.common.communication.DonationSummary;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.TreeSet;

/** Applies organization matching, filters, and ordering to available donations. */
final class DonationDiscovery {
    private DonationDiscovery() { }

    static List<DonationSummary> search(Organization org, List<Donation> available, DonationSearch search) {
        return available.stream()
                .map(d -> summarize(org, d))
                .filter(row -> search.mode() == DonationSearch.Mode.ALL || row.matches())
                .filter(row -> accepts(search, row))
                .sorted(order(search))
                .toList();
    }

    static DonationSummary summarize(Organization org, Donation donation) {
        Location pickup = donation.getPickupLocation();
        Location origin = org.getLocation();
        Double distance = origin != null && origin.hasValidCoordinates()
                && pickup != null && pickup.hasValidCoordinates() ? origin.distanceTo(pickup) : null;

        List<String> restrictions = new ArrayList<>();
        List<String> preferences = new ArrayList<>();
        OrganizationPreferences profile = org.getPreferences();
        if (profile != null) {
            restrictions.addAll(profile.dietaryRestrictions(donation));
            preferences.addAll(profile.preferenceMismatches(donation));
            if (distance != null && !profile.withinServiceArea(distance)) {
                preferences.add("Outside service area");
            }
        }
        if (org.getStorage() != null) {
            restrictions.addAll(org.getStorage().storageRestrictions(donation));
        }

        var categories = new TreeSet<String>(String.CASE_INSENSITIVE_ORDER);
        long quantity = 0;
        for (DonationItem item : donation.getItems()) {
            quantity += item.getQuantity();
            String category = item.getCategory();
            if (category != null && !category.isBlank()) categories.add(category.strip());
        }
        String pickupLabel = pickup == null ? null : pickup.getLabel();
        if ((pickupLabel == null || pickupLabel.isBlank()) && pickup != null && pickup.getAddress() != null) {
            pickupLabel = pickup.getAddress().getStreet();
        }
        boolean mappable = pickup != null && pickup.hasValidCoordinates();
        return new DonationSummary(donation.getId(), pickupLabel, distance,
                List.copyOf(categories), quantity, donation.totalWeightKg(), donation.getLatestPickupAt(),
                donation.getExpiresAt(), restrictions, preferences,
                mappable ? pickup.getLatitude() : null, mappable ? pickup.getLongitude() : null);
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
