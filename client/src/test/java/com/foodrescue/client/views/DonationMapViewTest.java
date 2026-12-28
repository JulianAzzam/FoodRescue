package com.foodrescue.client.views;

import com.foodrescue.common.communication.DonationSummary;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class DonationMapViewTest {
    private static DonationSummary row(List<String> restrictions, Double lat, Double lng) {
        return new DonationSummary(UUID.randomUUID(), "Back door", 2.25, List.of("Bread", "Soup"), 12, 4.5,
                LocalDateTime.of(2026, 12, 28, 18, 30), LocalDateTime.of(2026, 12, 28, 22, 0),
                restrictions, List.of(), lat, lng);
    }

    @Test void markerLabelShowsWhatAnOrganizationNeeds() {
        String text = DonationMapView.label(row(List.of(), 32.8, 35.0));
        assertTrue(text.startsWith("Back door — Bread, Soup"));
        assertTrue(text.contains("12 units, 4.5 kg"));
        assertTrue(text.contains("Latest pickup: 2026-12-28 18:30"));
        assertTrue(text.contains("2.3 km away"));
        assertTrue(text.contains("Matches your preferences"));
    }

    @Test void ineligibleDonationsSayWhy() {
        assertTrue(DonationMapView.label(row(List.of("Needs a freezer"), 32.8, 35.0))
                .endsWith("Not eligible: Needs a freezer"));
    }

    @Test void coordinatesComeAsAPair() {
        assertTrue(row(List.of(), 32.8, 35.0).hasPickupCoordinates());
        DonationSummary half = row(List.of(), 32.8, null);
        assertFalse(half.hasPickupCoordinates());
        assertNull(half.pickupLatitude());
    }

    @Test void oldConstructorStillWorksWithoutCoordinates() {
        var summary = new DonationSummary(UUID.randomUUID(), null, null, List.of(), 1, 1,
                LocalDateTime.now(), LocalDateTime.now(), List.of(), List.of());
        assertFalse(summary.hasPickupCoordinates());
        assertEquals("Pickup — Food", DonationMapView.title(summary));
    }
}
