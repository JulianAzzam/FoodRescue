package com.foodrescue.client.views;

import com.foodrescue.client.DonationClient;
import com.foodrescue.client.map.LocationService;
import com.foodrescue.client.map.LocationUnavailableException;
import com.foodrescue.client.map.MapService;
import com.foodrescue.client.map.MarkerKind;
import com.foodrescue.common.communication.DonationSearch;
import com.foodrescue.common.communication.DonationSummary;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.web.WebView;

import java.util.*;
import java.util.concurrent.CompletionException;

/**
 * POST-04: shows the available donations (SUC-14) as markers at their pickup point.
 * Data comes from the server through DonationClient; the map only displays it.
 */
public class DonationMapView {
    @FXML private WebView mapView;
    @FXML private Label status, selected;
    @FXML private ListView<String> unmapped;
    @FXML private Button myLocation;

    private MapService map;
    private LocationService locations = new LocationService();
    private DonationClient client;
    private UUID organizationId;
    private final Map<UUID, DonationSummary> shown = new HashMap<>();
    private int refreshVersion;

    @FXML public void initialize() {
        map = new MapService(mapView);
        map.setOnMarkerClick(id -> select(shown.get(id)));
        map.setOnMapClick((lat, lng) -> {
            map.showMyLocation(lat, lng, 0);
            status.setText("Location chosen on the map.");
        });
        map.setOnProblem(status::setText);
        unmapped.setPlaceholder(new Label("Every donation has a location"));
    }

    public void open(DonationClient client, UUID organizationId) {
        this.client = Objects.requireNonNull(client);
        this.organizationId = Objects.requireNonNull(organizationId);
        refresh();
    }

    /** For tests and other platforms: swap how the device location is read. */
    void useLocationService(LocationService service) {
        locations = Objects.requireNonNull(service);
    }

    @FXML private void refresh() {
        if (client == null) return;
        int version = ++refreshVersion;
        status.setText("Loading donations…");
        client.discover(new DonationSearch(organizationId, DonationSearch.Mode.ALL))
                .whenComplete((rows, failure) -> Platform.runLater(() -> {
                    if (version != refreshVersion) return;   // a newer refresh already started
                    if (failure != null) {
                        status.setText("Could not load donations: " + cause(failure).getMessage());
                        return;
                    }
                    show(rows);
                }));
    }

    private void show(List<DonationSummary> rows) {
        map.clearMarkers();
        shown.clear();
        List<String> missing = new ArrayList<>();
        for (DonationSummary row : rows) {
            if (row.hasPickupCoordinates()) {
                shown.put(row.donationId(), row);
                map.addMarker(row.donationId(), row.pickupLatitude(), row.pickupLongitude(), label(row), MarkerKind.RESTAURANT);
            } else {
                missing.add(title(row));
            }
        }
        unmapped.getItems().setAll(missing);
        if (!shown.isEmpty()) map.fitMarkers();
        status.setText(rows.isEmpty() ? "No available donations right now."
                : shown.size() + " on the map, " + missing.size() + " without a location.");
        selected.setText("Click a marker to see its details.");
    }

    @FXML private void locate() {
        myLocation.setDisable(true);
        status.setText("Finding your location…");
        locations.getCurrentLocation().whenComplete((fix, failure) -> Platform.runLater(() -> {
            myLocation.setDisable(false);
            if (failure != null) {
                Throwable why = cause(failure);
                status.setText(why instanceof LocationUnavailableException ? why.getMessage()
                        : "Could not find your location. Click the map to choose it.");
                return;
            }
            map.showMyLocation(fix.latitude(), fix.longitude(), fix.accuracyMeters());
            map.setCenter(fix.latitude(), fix.longitude(), 14);
            status.setText("Showing your location.");
        }));
    }

    private void select(DonationSummary row) {
        if (row != null) selected.setText(label(row));
    }

    static String title(DonationSummary row) {
        String place = row.pickupLabel() == null || row.pickupLabel().isBlank() ? "Pickup" : row.pickupLabel();
        return place + " — " + (row.categories().isEmpty() ? "Food" : String.join(", ", row.categories()));
    }

    static String label(DonationSummary row) {
        StringBuilder text = new StringBuilder(title(row))
                .append("\n").append(row.quantity()).append(" units, ")
                .append(String.format(Locale.ROOT, "%.1f kg", row.weightKg()))
                .append("\nLatest pickup: ").append(row.latestPickupAt().format(DonationViews.TIME));
        if (row.distanceKm() != null) text.append(String.format(Locale.ROOT, "\n%.1f km away", row.distanceKm()));
        text.append("\n").append(row.matches() ? "Matches your preferences"
                : row.eligible() ? "Eligible" : "Not eligible: " + String.join(", ", row.restrictions()));
        return text.toString();
    }

    private static Throwable cause(Throwable failure) {
        return failure instanceof CompletionException && failure.getCause() != null ? failure.getCause() : failure;
    }
}
