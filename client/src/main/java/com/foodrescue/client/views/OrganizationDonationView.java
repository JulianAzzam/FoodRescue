package com.foodrescue.client.views;

import com.foodrescue.client.DonationClient;
import com.foodrescue.common.communication.*;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static com.foodrescue.client.views.DonationViews.*;

public class OrganizationDonationView {
    @FXML private VBox filters, details;
    @FXML private TableView<DonationSummary> results;
    @FXML private ComboBox<String> mode, sort;
    @FXML private CheckBox descending;
    @FXML private TextField category, distance, min, max, from, until;
    @FXML private Label status;
    @FXML private String sectionStyle, hintStyle, warningStyle, goodStyle;
    private DonationClient client;
    private UUID organizationId;
    private int selectionVersion;
    private static final List<DonationSearch.Sort> SORT_FIELDS = List.of(DonationSearch.Sort.DISTANCE,
            DonationSearch.Sort.CATEGORY, DonationSearch.Sort.QUANTITY, DonationSearch.Sort.LATEST_PICKUP);

    @FXML public void initialize() {
        mode.getItems().setAll("Matching only", "All available");
        mode.getSelectionModel().selectFirst();
        sort.getItems().setAll("Distance", "Category", "Quantity", "Latest pickup");
        sort.getSelectionModel().selectLast();
        results.setPlaceholder(new Label("No donations to display"));
        results.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        column("Pickup", 130, d -> Objects.toString(d.pickupLabel(), "See details"));
        column("Category", 116, d -> String.join(", ", d.categories()));
        column("Units", 62, d -> Long.toString(d.quantity()));
        column("Km", 68, d -> d.distanceKm() == null ? "—" : String.format(Locale.ROOT, "%.1f", d.distanceKm()));
        column("Latest pickup", 142, d -> d.latestPickupAt().format(TIME).substring(5));
        column("Fit", 108, OrganizationDonationView::fit);
        results.getSelectionModel().selectedItemProperty().addListener((obs, old, row) -> select(row));
        from.setOnAction(e -> refresh());
        until.setOnAction(e -> refresh());
        category.setOnAction(e -> refresh());
    }

    private static String fit(DonationSummary row) {
        return row.matches() ? "Match" : row.eligible() ? "Eligible" : "Ineligible";
    }

    private void column(String title, int width, Function<DonationSummary, String> text) {
        TableColumn<DonationSummary, String> column = new TableColumn<>(title);
        column.setCellValueFactory(data -> new ReadOnlyStringWrapper(text.apply(data.getValue())));
        column.setPrefWidth(width);
        column.setSortable(false);
        results.getColumns().add(column);
    }

    public void open(DonationClient client, UUID organizationId) {
        this.client = client;
        this.organizationId = organizationId;
        refresh();
    }

    @FXML private void reset() {
        for (TextField field : List.of(category, distance, min, max, from, until)) field.clear();
        descending.setSelected(false);
        mode.getSelectionModel().selectFirst();
        sort.getSelectionModel().selectLast();
        refresh();
    }

    private DonationSearch query() {
        try {
            return new DonationSearch(organizationId,
                    mode.getSelectionModel().getSelectedIndex() == 0 ? DonationSearch.Mode.MATCHING : DonationSearch.Mode.ALL,
                    category.getText(), distance.getText().isBlank() ? null : Double.valueOf(distance.getText().strip()),
                    min.getText().isBlank() ? null : Long.valueOf(min.getText().strip()),
                    max.getText().isBlank() ? null : Long.valueOf(max.getText().strip()),
                    time(from, "Deadline from", true), time(until, "Deadline to", true),
                    SORT_FIELDS.get(sort.getSelectionModel().getSelectedIndex()), descending.isSelected());
        } catch (NumberFormatException invalid) {
            throw new IllegalArgumentException("Enter a numeric distance and whole numbers for units.");
        }
    }

    @FXML private void refresh() {
        DonationSearch search;
        try { search = query(); }
        catch (IllegalArgumentException invalid) {
            message(status, invalid.getMessage(), true);
            return;
        }
        filters.setDisable(true);
        results.getItems().clear();
        select(null);
        message(status, "Checking availability…", false);
        client.discover(search).whenCompleteAsync((rows, error) -> {
            filters.setDisable(false);
            if (error != null) {
                message(status, "Search failed. Check the connection and approved organization ID.", true);
                return;
            }
            results.getItems().setAll(rows);
            message(status, rows.isEmpty() ? "No results. Try All available or clear some filters."
                    : rows.size() + (rows.size() == 1 ? " donation" : " donations") + "   •   "
                    + mode.getValue() + "   •   Sorted by " + sort.getValue(), false);
            if (!rows.isEmpty()) results.getSelectionModel().selectFirst();
        }, Platform::runLater);
    }

    private void line(String value, String style) {
        Label label = new Label(value);
        label.setWrapText(true);
        label.setMinHeight(Label.USE_PREF_SIZE);
        label.setStyle(style);
        details.getChildren().add(label);
    }

    private void select(DonationSummary row) {
        int version = ++selectionVersion;
        details.getChildren().clear();
        if (row == null) {
            line("Select a donation to see details.", hintStyle);
            return;
        }
        line(fit(row), row.eligible() ? goodStyle : warningStyle);
        row.restrictions().forEach(reason -> line(reason, warningStyle));
        row.preferenceMismatches().forEach(reason -> line("Preference • " + reason, hintStyle));
        line("Loading details…", hintStyle);
        client.details(row.donationId()).whenCompleteAsync((donation, error) -> {
            if (version != selectionVersion) return;
            details.getChildren().removeLast();
            if (error != null) {
                line("Cannot load details. Refresh the list.", warningStyle);
                return;
            }
            showDetails(donation);
        }, Platform::runLater);
    }

    private void showDetails(DonationDetails d) {
        if (d.status() != com.foodrescue.common.enums.DonationStatus.AVAILABLE
                || java.time.LocalDateTime.now().isAfter(d.latestPickupAt())
                || !java.time.LocalDateTime.now().isBefore(d.expiresAt())) {
            details.getChildren().clear();
            line("No longer available. Refresh the list.", warningStyle);
            return;
        }
        line(String.format(Locale.ROOT, "Food • %.2f kg", d.totalWeightKg()), sectionStyle);
        for (var item : d.items()) {
            var food = item.food();
            line(item.quantity() + " × " + food.name() + " • " + item.unitWeightKg() + " kg each", goodStyle);
            line("Kosher: " + yes(food.kosher()) + "   /   Halal: " + yes(food.halal()), hintStyle);
            line("Allergens: " + listed(food.allergens()), food.allergens().isEmpty() ? hintStyle : warningStyle);
            line("Ingredients: " + listed(food.ingredients()), hintStyle);
        }
        line("Pickup", sectionStyle);
        var p = d.pickup();
        if (p != null) {
            line(Stream.of(p.label(), p.street(), p.city(), p.stateOrRegion(), p.postalCode(), p.country())
                    .filter(s -> s != null && !s.isBlank()).collect(Collectors.joining(", ")), "");
            line(p.latitude() + ", " + p.longitude(), hintStyle);
        }
        if (d.earliestPickupAt() != null) line("From " + TIME.format(d.earliestPickupAt()), "");
        line("By " + TIME.format(d.latestPickupAt()), "");
        line("Consume by " + TIME.format(d.expiresAt()), warningStyle);
        if (d.assignmentMode() != null) line(d.assignmentMode().name().replace('_', ' '), hintStyle);
        if (d.maxDeliveryDuration() != null) line("Delivery limit: " + d.maxDeliveryDuration().toMinutes() + " min", "");
        line("Handling", sectionStyle);
        if (d.preparedAt() != null) line("Prepared " + TIME.format(d.preparedAt()), "");
        if (d.storageRequirement() != null) line("Storage: " + d.storageRequirement(), goodStyle);
        line(d.foodCondition() + " • " + d.freshness(), "");
        line("Packaging: " + d.packaging(), "");
        line(d.handlingDeclaration(), "");
        if (d.bringContainers()) line("Bring containers", warningStyle);
        if (d.returnContainers()) line("Return containers after use", warningStyle);
        line("Donation " + d.donationId(), hintStyle);
    }

    private static String yes(boolean value) { return value ? "Yes" : "No"; }
    private static String listed(List<String> values) { return values.isEmpty() ? "None listed" : String.join(", ", values); }

    @FXML public void handleClaimDonation() { throw new UnsupportedOperationException(); }
    @FXML public void handleConfirmReceipt() { throw new UnsupportedOperationException(); }
}
