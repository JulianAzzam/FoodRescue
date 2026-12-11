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
        this.acceptedCategories = acceptedCategories;
        this.excludedAllergens = excludedAllergens;
        this.requireKosher = requireKosher;
        this.requireHalal = requireHalal;
        this.maxPickupDistanceKm = maxPickupDistanceKm;
        this.preferredAssignmentModes = preferredAssignmentModes;
    }

    public List<String> getAcceptedCategories() { return acceptedCategories; }
    public void setAcceptedCategories(List<String> acceptedCategories) { this.acceptedCategories = acceptedCategories; }
    public List<String> getExcludedAllergens() { return excludedAllergens; }
    public void setExcludedAllergens(List<String> excludedAllergens) { this.excludedAllergens = excludedAllergens; }
    public boolean isRequireKosher() { return requireKosher; }
    public void setRequireKosher(boolean requireKosher) { this.requireKosher = requireKosher; }
    public boolean isRequireHalal() { return requireHalal; }
    public void setRequireHalal(boolean requireHalal) { this.requireHalal = requireHalal; }
    public double getMaxPickupDistanceKm() { return maxPickupDistanceKm; }
    public void setMaxPickupDistanceKm(double maxPickupDistanceKm) { this.maxPickupDistanceKm = maxPickupDistanceKm; }
    public List<AssignmentMode> getPreferredAssignmentModes() { return preferredAssignmentModes; }
    public void setPreferredAssignmentModes(List<AssignmentMode> preferredAssignmentModes) { this.preferredAssignmentModes = preferredAssignmentModes; }
    public boolean matchesDonation(Donation donation) { throw new UnsupportedOperationException("Not implemented"); }
}
