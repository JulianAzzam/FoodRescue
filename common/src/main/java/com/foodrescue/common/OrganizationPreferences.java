package com.foodrescue.common;

import jakarta.persistence.*;

import com.foodrescue.common.enums.AssignmentMode;

import java.util.ArrayList;
import java.util.List;

@Embeddable
public class OrganizationPreferences {
    protected OrganizationPreferences() { }

    @ElementCollection
    @CollectionTable(name = "organization_accepted_categories", joinColumns = @JoinColumn(name = "organization_id"))
    @Column(name = "value")
    @OrderColumn(name = "position")
    private List<String> acceptedCategories = new ArrayList<>();
    @ElementCollection
    @CollectionTable(name = "organization_excluded_allergens", joinColumns = @JoinColumn(name = "organization_id"))
    @Column(name = "value")
    @OrderColumn(name = "position")
    private List<String> excludedAllergens = new ArrayList<>();
    // Hibernate may materialize an absent embedded profile with null scalar columns.
    private Boolean requireKosher;
    private Boolean requireHalal;
    private Double maxPickupDistanceKm;
    @ElementCollection
    @CollectionTable(name = "organization_preferred_assignment_modes", joinColumns = @JoinColumn(name = "organization_id"))
    @Column(name = "value")
    @OrderColumn(name = "position")
    @Enumerated(EnumType.STRING)
    private List<AssignmentMode> preferredAssignmentModes = new ArrayList<>();

    public static OrganizationPreferences unrestricted() {
        return new OrganizationPreferences(List.of(), List.of(), false, false, 0, List.of());
    }

    public OrganizationPreferences(List<String> acceptedCategories, List<String> excludedAllergens, boolean requireKosher, boolean requireHalal, double maxPickupDistanceKm, List<AssignmentMode> preferredAssignmentModes) {
        this.acceptedCategories = acceptedCategories == null ? new ArrayList<>() : new ArrayList<>(acceptedCategories);
        this.excludedAllergens = excludedAllergens == null ? new ArrayList<>() : new ArrayList<>(excludedAllergens);
        this.requireKosher = requireKosher;
        this.requireHalal = requireHalal;
        this.maxPickupDistanceKm = maxPickupDistanceKm;
        this.preferredAssignmentModes = preferredAssignmentModes == null ? new ArrayList<>() : new ArrayList<>(preferredAssignmentModes);
    }

    public List<String> getAcceptedCategories() { return acceptedCategories; }
    public void setAcceptedCategories(List<String> acceptedCategories) { this.acceptedCategories = acceptedCategories == null ? new ArrayList<>() : new ArrayList<>(acceptedCategories); }
    public List<String> getExcludedAllergens() { return excludedAllergens; }
    public void setExcludedAllergens(List<String> excludedAllergens) { this.excludedAllergens = excludedAllergens == null ? new ArrayList<>() : new ArrayList<>(excludedAllergens); }
    public boolean isRequireKosher() { return Boolean.TRUE.equals(requireKosher); }
    public void setRequireKosher(boolean requireKosher) { this.requireKosher = requireKosher; }
    public boolean isRequireHalal() { return Boolean.TRUE.equals(requireHalal); }
    public void setRequireHalal(boolean requireHalal) { this.requireHalal = requireHalal; }
    public double getMaxPickupDistanceKm() { return maxPickupDistanceKm == null ? 0 : maxPickupDistanceKm; }
    public void setMaxPickupDistanceKm(double maxPickupDistanceKm) { this.maxPickupDistanceKm = maxPickupDistanceKm; }
    public List<AssignmentMode> getPreferredAssignmentModes() { return preferredAssignmentModes; }
    public void setPreferredAssignmentModes(List<AssignmentMode> preferredAssignmentModes) { this.preferredAssignmentModes = preferredAssignmentModes == null ? new ArrayList<>() : new ArrayList<>(preferredAssignmentModes); }

    /** Mandatory restrictions apply to every item, even in the all-donations view. */
    public boolean meetsDietaryRequirements(Donation donation) {
        return dietaryRestrictions(donation).isEmpty();
    }

    public List<String> dietaryRestrictions(Donation donation) {
        if (donation == null || donation.getItems().isEmpty()) return List.of("Missing food details");
        if (requireKosher == null || requireHalal == null) return List.of("Organization dietary settings unavailable");
        var reasons = new java.util.LinkedHashSet<String>();
        for (DonationItem item : donation.getItems()) {
            if (requireKosher && !item.isKosher()) reasons.add("Kosher requirement unmet");
            if (requireHalal && !item.isHalal()) reasons.add("Halal requirement unmet");
            for (String allergen : item.getAllergens()) {
                if (containsLabel(excludedAllergens, allergen)) reasons.add("Excluded allergen: " + allergen);
            }
        }
        return List.copyOf(reasons);
    }

    /** Match food and assignment preferences without a service-area origin. */
    public boolean matchesDonation(Donation donation) {
        return meetsDietaryRequirements(donation) && preferenceMismatches(donation).isEmpty();
    }

    public List<String> preferenceMismatches(Donation donation) {
        List<String> reasons = new ArrayList<>();
        if (!acceptedCategories.isEmpty() && donation.getItems().stream()
                .noneMatch(item -> containsLabel(acceptedCategories, item.getCategory()))) {
            reasons.add("No preferred food category");
        }
        if (!preferredAssignmentModes.isEmpty() && !preferredAssignmentModes.contains(donation.getAssignmentMode())) {
            reasons.add("Assignment mode outside preferences");
        }
        return reasons;
    }

    public boolean matchesDonation(Donation donation, Location origin) {
        if (!matchesDonation(donation)) return false;
        if (getMaxPickupDistanceKm() <= 0) return true;
        Location pickup = donation.getPickupLocation();
        return origin != null && origin.hasValidCoordinates() && pickup != null && pickup.hasValidCoordinates()
                && withinServiceArea(origin.distanceTo(pickup));
    }

    public boolean withinServiceArea(Double distanceKm) {
        return getMaxPickupDistanceKm() <= 0 || (distanceKm != null && distanceKm <= getMaxPickupDistanceKm());
    }

    private static boolean containsLabel(List<String> values, String label) {
        return label != null && values.stream()
                .anyMatch(value -> value != null && value.strip().equalsIgnoreCase(label.strip()));
    }
}
