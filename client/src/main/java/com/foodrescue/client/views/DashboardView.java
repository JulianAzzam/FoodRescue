package com.foodrescue.client.views;

import com.foodrescue.client.ClientApp;

import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.VBox;
import com.foodrescue.common.communication.LoginResponse;
import com.foodrescue.common.enums.UserRole;

public class DashboardView {

    private ClientApp app;

    @FXML private Label dashboardTitle;
    @FXML private Label welcomeLabel;
    @FXML private Label roleLabel;
    @FXML private VBox actionsContainer;

    public void setApp(ClientApp app) {
        this.app = app;
    }

    @FXML
    public void initialize() {
    }

    @FXML
    public void handleLogout() {
        app.logout();
    }

    public void populateDashboard() {
        LoginResponse session = app.getCurrentSession();

        if (session == null) {
            app.showLoginView();
            return;
        }

        UserRole role = session.getRole();

        String title = switch (role) {
            case RESTAURANT -> "Restaurant Dashboard";
            case ORGANIZATION -> "Organization Dashboard";
            case VOLUNTEER -> "Volunteer Dashboard";
            case ADMIN -> "Administrator Dashboard";
        };

        dashboardTitle.setText(title);
        welcomeLabel.setText("Welcome, " + session.getName());
        roleLabel.setText("Account type: " + role);

        // The actions each role can open from its dashboard
        actionsContainer.getChildren().clear();
        if (role == UserRole.RESTAURANT) {
            actionsContainer.getChildren().add(
                    actionButton("Manage my menu", () -> app.showMenuView()));
            actionsContainer.getChildren().add(actionButton("Create donation", () -> app.showDonations(false)));
        } else if (role == UserRole.ORGANIZATION) {
            actionsContainer.getChildren().add(actionButton("Find donations", () -> app.showDonations(false)));
            actionsContainer.getChildren().add(actionButton("Donation map", () -> app.showDonationMap()));
        }
        if (role != UserRole.ADMIN) {
            actionsContainer.getChildren().add(actionButton(
                    role == UserRole.ORGANIZATION ? "Reservations and deliveries" : "Deliveries",
                    () -> app.showDonations(true)));
        }
    }

    private Button actionButton(String text, Runnable action) {
        Button button = new Button(text);
        button.setPrefWidth(240);
        button.setStyle("-fx-background-color: #23764b; -fx-text-fill: white; -fx-padding: 10 20;");
        button.setOnAction(event -> action.run());
        return button;
    }
}
