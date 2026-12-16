package com.foodrescue.client.views;

import com.foodrescue.client.DonationClient;
import com.foodrescue.common.communication.*;
import com.foodrescue.common.enums.AssignmentMode;
import com.foodrescue.common.enums.StorageRequirement;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.*;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.*;

import static com.foodrescue.client.views.DonationViews.*;

public class RestaurantDonationView {
    @FXML private VBox form, menuRows;
    @FXML private Label status, total;
    @FXML private String hintStyle;
    @FXML private Button publish;
    @FXML private TextField prepared, earliest, latest, expiry, minutes, condition, freshness, packaging, handling;
    @FXML private TextField place, latitude, longitude;
    @FXML private ComboBox<String> assignment, storage;
    @FXML private CheckBox custom, bring, returns;
    private DonationClient client;
    private UUID restaurantId;
    private final List<Row> rows = new ArrayList<>();
    private static final List<AssignmentMode> ARRANGEMENTS = List.of(AssignmentMode.RESTAURANT_DELIVER,
            AssignmentMode.ORGANIZATION_VOLUNTEER, AssignmentMode.OPEN_VOLUNTEER);
    private static final List<StorageRequirement> STORAGE_TYPES = List.of(StorageRequirement.AMBIENT,
            StorageRequirement.REFRIGERATED, StorageRequirement.FROZEN);
    private boolean validationError;

    private record Row(DonationMenuItem item, CheckBox chosen, TextField quantity, TextField weight) {
        CreateDonationRequest.Selection selection() {
            try {
                int count = Integer.parseInt(quantity.getText().strip());
                double kg = Double.parseDouble(weight.getText().strip());
                if (count > 0 && Double.isFinite(kg * count) && kg > 0) {
                    return new CreateDonationRequest.Selection(item.menuItemId(), count, kg);
                }
            } catch (NumberFormatException ignored) { }
            throw new IllegalArgumentException("Enter a positive whole quantity and kg per unit for " + item.name() + ".");
        }
    }

    @FXML public void initialize() {
        assignment.getItems().setAll("Restaurant delivery", "Organization volunteer", "Open to volunteers");
        assignment.getSelectionModel().selectLast();
        storage.getItems().setAll("Ambient", "Refrigerated", "Frozen");
        form.addEventFilter(javafx.scene.input.KeyEvent.KEY_PRESSED, event -> clearValidation());
        form.addEventFilter(javafx.event.ActionEvent.ACTION, event -> clearValidation());
    }

    private void clearValidation() {
        if (validationError) {
            validationError = false;
            message(status, "Complete the form to publish.", false);
        }
    }

    public void open(DonationClient client, UUID restaurantId) {
        this.client = client;
        this.restaurantId = restaurantId;
        loadMenu();
    }

    @FXML private void loadMenu() {
        form.setDisable(true);
        publish.setDisable(true);
        message(status, "Loading menu…", false);
        client.menu(restaurantId).whenCompleteAsync((items, error) -> {
            form.setDisable(false);
            if (error != null) {
                message(status, "Cannot load menu. Check the connection, approved restaurant ID and saved menu.", true);
                return;
            }
            rows.clear();
            menuRows.getChildren().clear();
            items.forEach(this::addRow);
            updateTotal();
            publish.setDisable(items.isEmpty());
            message(status, items.isEmpty() ? "Save a menu item before publishing." : "Select food and complete the form.", false);
        }, Platform::runLater);
    }

    private void addRow(DonationMenuItem item) {
        var chosen = new CheckBox(item.name());
        chosen.setStyle("-fx-font-weight: bold;");
        var info = new Label(Objects.toString(item.category(), "Other") + "   •   Allergens: "
                + (item.allergens().isEmpty() ? "None listed" : String.join(", ", item.allergens())));
        info.setStyle(hintStyle);
        info.setWrapText(true);
        var description = new VBox(4, chosen, info);
        description.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(description, Priority.ALWAYS);
        var count = new TextField();
        var kg = new TextField();
        count.setPromptText("Quantity");
        kg.setPromptText("kg per unit");
        for (TextField field : List.of(count, kg)) {
            field.setPrefWidth(114);
            field.setMinWidth(100);
            field.disableProperty().bind(chosen.selectedProperty().not());
            field.textProperty().addListener((obs, old, value) -> updateTotal());
        }
        chosen.selectedProperty().addListener((obs, old, value) -> updateTotal());
        rows.add(new Row(item, chosen, count, kg));
        var line = new HBox(12, description, count, kg);
        line.setAlignment(Pos.CENTER_LEFT);
        menuRows.getChildren().add(line);
    }

    private List<CreateDonationRequest.Selection> selections() {
        return rows.stream().filter(row -> row.chosen.isSelected()).map(Row::selection).toList();
    }

    private void updateTotal() {
        clearValidation();
        try {
            var items = selections();
            total.setText(String.format(Locale.ROOT, "%d units   /   %.2f kg",
                    items.stream().mapToLong(CreateDonationRequest.Selection::quantity).sum(),
                    items.stream().mapToDouble(i -> i.quantity() * i.unitWeightKg()).sum()));
        } catch (IllegalArgumentException invalid) {
            total.setText("Enter quantity and weight");
        }
    }

    private String required(TextField field, String name) {
        String value = field.getText().strip();
        if (value.isEmpty() || value.length() > 255) {
            field.requestFocus();
            throw new IllegalArgumentException(name + " must contain 1 to 255 characters.");
        }
        return value;
    }

    private PickupLocation pickup() {
        if (!custom.isSelected()) return null;
        String label = required(place, "Pickup address");
        try {
            double lat = Double.parseDouble(latitude.getText());
            double lon = Double.parseDouble(longitude.getText());
            if (Math.abs(lat) <= 90 && Math.abs(lon) <= 180) {
                return new PickupLocation(lat, lon, label, null, null, null, null, null);
            }
        } catch (NumberFormatException ignored) { }
        throw new IllegalArgumentException("Use latitude from −90 to 90 and longitude from −180 to 180.");
    }

    private CreateDonationRequest request() {
        var items = selections();
        if (items.isEmpty()) throw new IllegalArgumentException("Select at least one menu item.");
        var made = time(prepared, "Preparation time", true);
        var start = time(earliest, "Earliest pickup", true);
        var end = time(latest, "Latest pickup", false);
        var expires = time(expiry, "Consumption deadline", false);
        var now = LocalDateTime.now();
        if (made != null && made.isAfter(now)) throw new IllegalArgumentException("Preparation cannot be in the future.");
        if (!end.isAfter(now) || (start != null && start.isAfter(end))) {
            throw new IllegalArgumentException("Latest pickup must be in the future and cannot precede earliest pickup.");
        }
        if (!expires.isAfter(end)) throw new IllegalArgumentException("Consumption deadline must follow latest pickup.");
        int duration;
        try { duration = Integer.parseInt(minutes.getText().strip()); }
        catch (NumberFormatException ex) { duration = 0; }
        if (duration <= 0) throw new IllegalArgumentException("Enter a positive delivery duration in whole minutes.");
        if (storage.getValue() == null) throw new IllegalArgumentException("Select a storage requirement.");
        return new CreateDonationRequest(restaurantId, items, pickup(),
                ARRANGEMENTS.get(assignment.getSelectionModel().getSelectedIndex()),
                made, start, end, expires, Duration.ofMinutes(duration),
                STORAGE_TYPES.get(storage.getSelectionModel().getSelectedIndex()),
                required(condition, "Food condition"), required(freshness, "Freshness"),
                required(packaging, "Packaging"), required(handling, "Handling declaration"),
                bring.isSelected(), returns.isSelected());
    }

    @FXML public void handleCreateDonation() {
        CreateDonationRequest draft;
        try { draft = request(); }
        catch (IllegalArgumentException invalid) {
            validationError = true;
            message(status, invalid.getMessage(), true);
            return;
        }
        publish.setDisable(true);
        form.setDisable(true);
        message(status, "Publishing…", false);
        client.create(draft).whenCompleteAsync((saved, error) -> {
            form.setDisable(false);
            publish.setDisable(false);
            if (error != null) {
                message(status, "Publication unconfirmed. Check available donations before retrying.", true);
                return;
            }
            for (Row row : rows) {
                row.chosen.setSelected(false);
                row.quantity.clear();
                row.weight.clear();
            }
            for (TextField field : List.of(prepared, earliest, latest, expiry, minutes, condition, freshness,
                    packaging, handling, place, latitude, longitude)) field.clear();
            for (CheckBox box : List.of(custom, bring, returns)) box.setSelected(false);
            storage.getSelectionModel().clearSelection();
            message(status, "Published • " + saved.donationId(), false);
        }, Platform::runLater);
    }

    @FXML public void handleUpdateDonation() { throw new UnsupportedOperationException(); }
    @FXML public void handleCancelDonation() { throw new UnsupportedOperationException(); }
}
