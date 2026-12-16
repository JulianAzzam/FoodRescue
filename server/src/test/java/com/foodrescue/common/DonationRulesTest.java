package com.foodrescue.common;

import com.foodrescue.common.enums.AssignmentMode;
import com.foodrescue.common.enums.DonationStatus;
import com.foodrescue.common.enums.StorageRequirement;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class DonationRulesTest {
    private final MenuItem menu = new MenuItem(UUID.randomUUID(), "Bread", true, true,
            List.of("Wheat"), List.of("Flour"), "Bakery");
    private final Donation donation = new Donation();
    private final LocalDateTime deadline = LocalDateTime.of(2026, 12, 15, 19, 0);
    private final Location origin = new Location(0, 0, null, "Origin");

    @Test
    void menuSnapshotIsIndependentAndLinkedToDonation() {
        DonationItem item = DonationItem.fromMenuItem(menu, 3, 0.5);
        donation.addItem(item);
        menu.getAllergens().clear();
        menu.getIngredients().clear();
        menu.setCategory("Other");
        assertNotEquals(menu.getId(), item.getId());
        assertEquals(List.of("Wheat"), item.getAllergens());
        assertEquals(List.of("Flour"), item.getIngredients());
        assertEquals("Bakery", item.getCategory());
        assertSame(donation, item.getDonation());
    }

    @Test
    void weightIncludesAllUnits() {
        assertEquals(0, donation.totalWeightKg());
        donation.addItem(DonationItem.fromMenuItem(menu, 3, 0.5));
        donation.addItem(DonationItem.fromMenuItem(menu, 2, 0.25));
        assertEquals(2, donation.totalWeightKg());
    }

    @Test
    void invalidQuantitiesAndWeightsAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> DonationItem.fromMenuItem(menu, 0, 1));
        for (double weight : new double[]{0, -1, Double.NaN, Double.POSITIVE_INFINITY}) {
            assertThrows(IllegalArgumentException.class, () -> DonationItem.fromMenuItem(menu, 1, weight));
        }
    }

    @Test
    void pickupDeadlineOnlyAppliesBeforeCollection() {
        donation.setLatestPickupAt(deadline);
        assertFalse(donation.isExpiredAt(deadline));
        assertTrue(donation.isExpiredAt(deadline.plusSeconds(1)));
        donation.setOriginalPickupAt(deadline);
        assertFalse(donation.isExpiredAt(deadline.plusSeconds(1)));
    }

    @Test
    void consumptionDeadlineAndExplicitExpiryAreRespected() {
        donation.setExpiresAt(deadline);
        assertFalse(donation.isExpiredAt(deadline.minusSeconds(1)));
        assertTrue(donation.isExpiredAt(deadline));
        donation.setStatus(DonationStatus.EXPIRED);
        assertTrue(donation.isExpiredAt(deadline.minusDays(1)));
    }

    @Test
    void distanceUsesKilometres() {
        assertEquals(0, origin.distanceTo(origin));
        assertEquals(111.195, origin.distanceTo(new Location(0, 1, null, null)), 0.001);
        assertThrows(IllegalArgumentException.class, () -> origin.distanceTo(new Location(91, 0, null, null)));
    }

    @Test
    void storageRequiresEnoughRemainingCapacity() {
        Storage storage = new Storage(null, 5, 3, false, false, 20);
        donation.setStorageRequirement(StorageRequirement.AMBIENT);
        assertFalse(storage.canStore(donation));
        donation.addItem(DonationItem.fromMenuItem(menu, 4, 0.5));
        assertTrue(storage.canStore(donation));
        storage.setCurrentLoadKg(3.1);
        assertFalse(storage.canStore(donation));
        storage.setCurrentLoadKg(6);
        assertEquals(0, storage.availableCapacityKg());
    }

    @Test
    void coldStorageTypesAreDistinct() {
        Storage storage = new Storage(null, 5, 0, true, false, 4);
        donation.addItem(DonationItem.fromMenuItem(menu, 1, 1));
        assertFalse(storage.canStore(donation));
        donation.setStorageRequirement(StorageRequirement.REFRIGERATED);
        assertTrue(storage.canStore(donation));
        donation.setStorageRequirement(StorageRequirement.FROZEN);
        assertFalse(storage.canStore(donation));
        storage.setHasFreezer(true);
        assertTrue(storage.canStore(donation));
    }

    @Test
    void everyItemMustMeetDietaryRestrictions() {
        var prefs = new OrganizationPreferences(null, null, true, true, 0, null);
        assertFalse(prefs.matchesDonation(donation));
        donation.addItem(DonationItem.fromMenuItem(menu, 1, 1));
        assertTrue(prefs.matchesDonation(donation));
        DonationItem other = DonationItem.fromMenuItem(menu, 1, 1);
        donation.addItem(other);
        other.setHalal(false);
        assertFalse(prefs.meetsDietaryRequirements(donation));
        other.setHalal(true);
        other.setKosher(false);
        assertFalse(prefs.meetsDietaryRequirements(donation));
        other.setKosher(true);
        prefs.setExcludedAllergens(List.of(" wheat "));
        assertFalse(prefs.meetsDietaryRequirements(donation));
    }

    @Test
    void preferencesDoNotChangeDietaryEligibility() {
        var prefs = new OrganizationPreferences(List.of("bakery"), null, false, false,
                10, List.of(AssignmentMode.OPEN_VOLUNTEER));
        donation.addItem(DonationItem.fromMenuItem(menu, 1, 1));
        donation.setPickupLocation(origin);
        assertFalse(prefs.matchesDonation(donation, origin));
        donation.setAssignmentMode(AssignmentMode.OPEN_VOLUNTEER);
        assertTrue(prefs.matchesDonation(donation, origin));
        assertFalse(prefs.matchesDonation(donation, new Location(1, 0, null, null)));
        prefs.setAcceptedCategories(List.of("Fruit"));
        assertFalse(prefs.matchesDonation(donation, origin));
        assertTrue(prefs.meetsDietaryRequirements(donation));
    }
}
