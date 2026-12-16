package com.foodrescue.client.views;

import com.foodrescue.client.ClientApp;
import com.foodrescue.common.communication.AuthenticatedPayload;
import com.foodrescue.common.communication.LoginResponse;
import com.foodrescue.common.communication.MenuItemData;
import com.foodrescue.common.communication.Request;
import com.foodrescue.common.communication.RequestType;
import com.foodrescue.common.communication.Response;
import javafx.application.Platform;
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

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Boundary class for DEV-05 (restaurant menu management).
 * Shows the restaurant's menu and lets it add, edit and remove items.
 *
 * Connected mode (opened from the restaurant dashboard): every action is sent to the
 * server, and the table changes only after the server replies OK. All business rules
 * live on the server in MenuController; this class only collects input and shows results.
 *
 * Preview mode (MenuViewPreview, no server): the table is a local list, for trying the screen.
 */
public class MenuView {

    @FXML private TableView<MenuItemData> menuTable;
    @FXML private TableColumn<MenuItemData, String> nameColumn;
    @FXML private TableColumn<MenuItemData, String> categoryColumn;
    @FXML private TableColumn<MenuItemData, String> kosherColumn;
    @FXML private TableColumn<MenuItemData, String> halalColumn;

    @FXML private TextField nameField;
    @FXML private TextField categoryField;
    @FXML private TextField allergensField;
    @FXML private TextField ingredientsField;
    @FXML private CheckBox kosherCheck;
    @FXML private CheckBox halalCheck;

    @FXML private Button updateButton;
    @FXML private Button removeButton;
    @FXML private Button backButton;
    @FXML private Label statusLabel;

    private final ObservableList<MenuItemData> items = FXCollections.observableArrayList();

    /** Null in preview mode. */
    private ClientApp app;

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
        showBackButton(false);
    }

    /** Connected mode: called by ClientApp after loading the screen. Loads the menu from the server. */
    public void setApp(ClientApp app) {
        this.app = app;
        showBackButton(true);
        loadMenu();
    }

    @SuppressWarnings("unchecked")
    private void loadMenu() {
        showInfo("Loading your menu…");
        send(RequestType.GET_MY_MENU, null, response -> {
            items.setAll((List<MenuItemData>) response.getPayload());
            showInfo(items.isEmpty() ? "Your menu is empty. Add your first dish below." : "");
        });
    }

    @FXML
    public void handleAddMenuItem() {
        MenuItemData item = readForm(null);
        if (item == null) {
            return;
        }
        if (app == null) {                     // preview mode
            items.add(item);
            showInfo("Added " + item.getName());
            handleClearForm();
            return;
        }
        send(RequestType.ADD_MENU_ITEM, item, response -> {
            MenuItemData saved = (MenuItemData) response.getPayload();
            items.add(saved);
            showInfo("Added " + saved.getName());
            handleClearForm();
        });
    }

    @FXML
    public void handleUpdateMenuItem() {
        MenuItemData selected = menuTable.getSelectionModel().getSelectedItem();
        if (selected == null) {
            showError("Select an item in the table first");
            return;
        }
        MenuItemData changes = readForm(selected.getId());
        if (changes == null) {
            return;
        }
        if (app == null) {                     // preview mode
            replace(selected, changes);
            showInfo("Updated " + changes.getName());
            return;
        }
        send(RequestType.UPDATE_MENU_ITEM, changes, response -> {
            MenuItemData saved = (MenuItemData) response.getPayload();
            replace(selected, saved);
            showInfo("Updated " + saved.getName());
        });
    }

    @FXML
    public void handleRemoveMenuItem() {
        MenuItemData selected = menuTable.getSelectionModel().getSelectedItem();
        if (selected == null) {
            showError("Select an item in the table first");
            return;
        }
        if (app == null) {                     // preview mode
            items.remove(selected);
            showInfo("Removed " + selected.getName());
            handleClearForm();
            return;
        }
        send(RequestType.REMOVE_MENU_ITEM, selected.getId(), response -> {
            items.remove(selected);
            showInfo("Removed " + selected.getName());
            handleClearForm();
        });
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

    @FXML
    public void handleBack() {
        if (app != null) {
            app.showDashboardView();
        }
    }

    // ---------- talking to the server ----------

    /**
     * Sends one request with the session id, and runs onSuccess on the JavaFX thread
     * if the server replies OK. Otherwise shows the server's error message.
     */
    private void send(RequestType type, Serializable data, Consumer<Response> onSuccess) {
        LoginResponse session = app.getCurrentSession();
        if (session == null || app.getClient() == null) {
            showError("You are not logged in.");
            return;
        }
        menuTable.getParent().setDisable(true);
        Request request = new Request(type, new AuthenticatedPayload(session.getSessionId(), data));
        app.getClient().send(request).whenComplete((response, failure) -> Platform.runLater(() -> {
            menuTable.getParent().setDisable(false);
            if (failure != null) {
                showError("Could not reach the server.");
            } else if (!response.isSuccess()) {
                showError(response.getError());
            } else {
                onSuccess.accept(response);
            }
        }));
    }

    // ---------- helpers ----------

    // Builds an item from the form, or returns null (with a message) if the name is empty.
    // The server checks all the real rules; this is only a quick check for the user.
    private MenuItemData readForm(UUID id) {
        String name = nameField.getText() == null ? "" : nameField.getText().trim();
        if (name.isEmpty()) {
            showError("Name is required");
            return null;
        }
        return new MenuItemData(
                id,
                name,
                categoryField.getText() == null ? "" : categoryField.getText().trim(),
                kosherCheck.isSelected(),
                halalCheck.isSelected(),
                splitList(allergensField.getText()),
                splitList(ingredientsField.getText()));
    }

    private void fillForm(MenuItemData item) {
        nameField.setText(item.getName());
        categoryField.setText(item.getCategory());
        allergensField.setText(String.join(", ", item.getAllergens()));
        ingredientsField.setText(String.join(", ", item.getIngredients()));
        kosherCheck.setSelected(item.isKosher());
        halalCheck.setSelected(item.isHalal());
    }

    private void replace(MenuItemData oldItem, MenuItemData newItem) {
        int index = items.indexOf(oldItem);
        if (index >= 0) {
            items.set(index, newItem);
            menuTable.getSelectionModel().select(index);
        }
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

    private void showBackButton(boolean visible) {
        if (backButton != null) {
            backButton.setVisible(visible);
            backButton.setManaged(visible);
        }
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
