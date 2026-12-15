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
    private boolean requireKosher;
    private boolean requireHalal;
    private double maxPickupDistanceKm;
    @ElementCollection
    @CollectionTable(name = "organization_preferred_assignment_modes", joinColumns = @JoinColumn(name = "organization_id"))
    @Column(name = "value")
    @OrderColumn(name = "position")
    @Enumerated(EnumType.STRING)
    private List<AssignmentMode> preferredAssignmentModes = new ArrayList<>();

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
    public boolean isRequireKosher() { return requireKosher; }
    public void setRequireKosher(boolean requireKosher) { this.requireKosher = requireKosher; }
    public boolean isRequireHalal() { return requireHalal; }
    public void setRequireHalal(boolean requireHalal) { this.requireHalal = requireHalal; }
    public double getMaxPickupDistanceKm() { return maxPickupDistanceKm; }
    public void setMaxPickupDistanceKm(double maxPickupDistanceKm) { this.maxPickupDistanceKm = maxPickupDistanceKm; }
    public List<AssignmentMode> getPreferredAssignmentModes() { return preferredAssignmentModes; }
    public void setPreferredAssignmentModes(List<AssignmentMode> preferredAssignmentModes) { this.preferredAssignmentModes = preferredAssignmentModes == null ? new ArrayList<>() : new ArrayList<>(preferredAssignmentModes); }

    /** Mandatory restrictions apply to every item, even in the all-donations view. */
    public boolean meetsDietaryRequirements(Donation donation) {
        if (donation == null || donation.getItems().isEmpty()) return false;
        for (DonationItem item : donation.getItems()) {
            if (requireKosher && !item.isKosher() || requireHalal && !item.isHalal()) return false;
            if (item.getAllergens().stream().anyMatch(a -> containsLabel(excludedAllergens, a))) {
                return false;
            }
        }
        return true;
    }

    /** Match food and assignment preferences without a service-area origin. */
    public boolean matchesDonation(Donation donation) {
        return meetsDietaryRequirements(donation)
                && (acceptedCategories.isEmpty() || donation.getItems().stream()
                    .anyMatch(item -> containsLabel(acceptedCategories, item.getCategory())))
                && (preferredAssignmentModes.isEmpty()
                    || preferredAssignmentModes.contains(donation.getAssignmentMode()));
    }

    public boolean matchesDonation(Donation donation, Location origin) {
        if (!matchesDonation(donation)) return false;
        if (maxPickupDistanceKm <= 0) return true;
        return origin != null && donation.getPickupLocation() != null
                && origin.distanceTo(donation.getPickupLocation()) <= maxPickupDistanceKm;
    }

    private static boolean containsLabel(List<String> values, String label) {
        return label != null && values.stream()
                .anyMatch(value -> value != null && value.strip().equalsIgnoreCase(label.strip()));
    }
}
