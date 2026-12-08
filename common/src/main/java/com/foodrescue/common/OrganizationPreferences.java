package com.foodrescue.common;

import com.foodrescue.common.enums.AssignmentMode;

import java.util.ArrayList;

public class OrganizationPreferences {
    private ArrayList<String> acceptedCategories;
    private ArrayList<String> excludedAllergens;
    private boolean requireKosher;
    private boolean requireHalal;
    private double maxPickupDistanceKm;
    private ArrayList<AssignmentMode> preferredAssignmentModes;

    public OrganizationPreferences(ArrayList<String> acceptedCategories, ArrayList<String> excludedAllergens, boolean requireKosher, boolean requireHalal, double maxPickupDistanceKm, ArrayList<AssignmentMode> preferredAssignmentModes) {
        this.acceptedCategories = acceptedCategories;
        this.excludedAllergens = excludedAllergens;
        this.requireKosher = requireKosher;
        this.requireHalal = requireHalal;
        this.maxPickupDistanceKm = maxPickupDistanceKm;
        this.preferredAssignmentModes = preferredAssignmentModes;
    }

    public ArrayList<String> getAcceptedCategories() { return acceptedCategories; }
    public void setAcceptedCategories(ArrayList<String> acceptedCategories) { this.acceptedCategories = acceptedCategories; }
    public ArrayList<String> getExcludedAllergens() { return excludedAllergens; }
    public void setExcludedAllergens(ArrayList<String> excludedAllergens) { this.excludedAllergens = excludedAllergens; }
    public boolean isRequireKosher() { return requireKosher; }
    public void setRequireKosher(boolean requireKosher) { this.requireKosher = requireKosher; }
    public boolean isRequireHalal() { return requireHalal; }
    public void setRequireHalal(boolean requireHalal) { this.requireHalal = requireHalal; }
    public double getMaxPickupDistanceKm() { return maxPickupDistanceKm; }
    public void setMaxPickupDistanceKm(double maxPickupDistanceKm) { this.maxPickupDistanceKm = maxPickupDistanceKm; }
    public ArrayList<AssignmentMode> getPreferredAssignmentModes() { return preferredAssignmentModes; }
    public void setPreferredAssignmentModes(ArrayList<AssignmentMode> preferredAssignmentModes) { this.preferredAssignmentModes = preferredAssignmentModes; }
    public boolean matchesDonation(Donation donation) { throw new UnsupportedOperationException("Not implemented"); }
}
