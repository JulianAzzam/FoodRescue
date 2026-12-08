package com.foodrescue.client.views;

import com.foodrescue.common.MenuItem;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;

import java.util.ArrayList;
import java.util.Arrays;

/**
 * Boundary class for DEV-05 (restaurant menu management).
 * Shows the restaurant's menu and lets it add, edit and remove items.
 * All business rules live on the server in MenuController; this class
 * only collects input and shows results.
 */
public class MenuView {

    @FXML private TableView<MenuItem> menuTable;
    @FXML private TableColumn<MenuItem, String> nameColumn;
    @FXML private TableColumn<MenuItem, String> categoryColumn;
    @FXML private TableColumn<MenuItem, String> kosherColumn;
    @FXML private TableColumn<MenuItem, String> halalColumn;

    @FXML private TextField nameField;
    @FXML private TextField categoryField;
    @FXML private TextField allergensField;
    @FXML private TextField ingredientsField;
    @FXML private CheckBox kosherCheck;
    @FXML private CheckBox halalCheck;

    @FXML private Button updateButton;
    @FXML private Button removeButton;
    @FXML private Label statusLabel;

    // TODO(DEV-03): this list is local for now. When OCSF is ready, fill it from
    // the server's MenuController.getMenu(restaurantId) and refresh it after
    // every add / update / remove reply from the server.
    private final ObservableList<MenuItem> items = FXCollections.observableArrayList();

    @FXML
    public void initialize() {
        // Tell each column which value to show
        nameColumn.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getName()));
        categoryColumn.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getCategory()));
        kosherColumn.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().isKosher() ? "Yes" : "No"));
        halalColumn.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().isHalal() ? "Yes" : "No"));
        menuTable.setItems(items);

        // Clicking a row copies it into the form so it can be edited
        menuTable.getSelectionModel().selectedItemProperty().addListener(
                (obs, oldItem, selected) -> {
                    boolean hasSelection = selected != null;
                    updateButton.setDisable(!hasSelection);
                    removeButton.setDisable(!hasSelection);
                    if (hasSelection) {
                        fillForm(selected);
                    }
                });
        updateButton.setDisable(true);
        removeButton.setDisable(true);
    }

    @FXML
    public void handleAddMenuItem() {
        MenuItem item = readForm();
        if (item == null) {
            return;
        }
        // TODO(DEV-03): send an "ADD_MENU_ITEM" request to the server
        // (MenuController.addMenuItem) and add the item only after it replies OK;
        // show the server's error message in statusLabel otherwise.
        items.add(item);
        showInfo("Added " + item.getName());
        handleClearForm();
    }

    @FXML
    public void handleUpdateMenuItem() {
        MenuItem selected = menuTable.getSelectionModel().getSelectedItem();
        if (selected == null) {
            showError("Select an item in the table first");
            return;
        }
        MenuItem changes = readForm();
        if (changes == null) {
            return;
        }
        // TODO(DEV-03): send an "UPDATE_MENU_ITEM" request
        // (MenuController.updateMenuItem) with selected.getId() and the changes.
        selected.setName(changes.getName());
        selected.setCategory(changes.getCategory());
        selected.setKosher(changes.isKosher());
        selected.setHalal(changes.isHalal());
        selected.setAllergens(changes.getAllergens());
        selected.setIngredients(changes.getIngredients());
        menuTable.refresh();
        showInfo("Updated " + selected.getName());
    }

    @FXML
    public void handleRemoveMenuItem() {
        MenuItem selected = menuTable.getSelectionModel().getSelectedItem();
        if (selected == null) {
            showError("Select an item in the table first");
            return;
        }
        // TODO(DEV-03): send a "REMOVE_MENU_ITEM" request
        // (MenuController.removeMenuItem) with selected.getId().
        items.remove(selected);
        showInfo("Removed " + selected.getName());
        handleClearForm();
    }

    @FXML
    public void handleClearForm() {
        menuTable.getSelectionModel().clearSelection();
        nameField.clear();
        categoryField.clear();
        allergensField.clear();
        ingredientsField.clear();
        kosherCheck.setSelected(false);
        halalCheck.setSelected(false);
    }

    // ---------- helpers ----------

    // Builds a MenuItem from the form, or returns null (with a message) if the name is empty.
    // The server checks all the real rules; this is only a quick check for the user.
    private MenuItem readForm() {
        String name = nameField.getText() == null ? "" : nameField.getText().trim();
        if (name.isEmpty()) {
            showError("Name is required");
            return null;
        }
        return new MenuItem(
                null,
                name,
                kosherCheck.isSelected(),
                halalCheck.isSelected(),
                splitList(allergensField.getText()),
                splitList(ingredientsField.getText()),
                categoryField.getText() == null ? "" : categoryField.getText().trim());
    }

    private void fillForm(MenuItem item) {
        nameField.setText(item.getName());
        categoryField.setText(item.getCategory());
        allergensField.setText(item.getAllergens() == null ? "" : String.join(", ", item.getAllergens()));
        ingredientsField.setText(item.getIngredients() == null ? "" : String.join(", ", item.getIngredients()));
        kosherCheck.setSelected(item.isKosher());
        halalCheck.setSelected(item.isHalal());
    }

    // "gluten, sesame" -> ["gluten", "sesame"]
    private static ArrayList<String> splitList(String text) {
        ArrayList<String> result = new ArrayList<>();
        if (text == null || text.isBlank()) {
            return result;
        }
        Arrays.stream(text.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .forEach(result::add);
        return result;
    }

    private void showInfo(String message) {
        statusLabel.setStyle("-fx-text-fill: #2e7d32;");
        statusLabel.setText(message);
    }

    private void showError(String message) {
        statusLabel.setStyle("-fx-text-fill: #c62828;");
        statusLabel.setText(message);
    }
}
