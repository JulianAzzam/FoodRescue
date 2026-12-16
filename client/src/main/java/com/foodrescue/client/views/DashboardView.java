package com.foodrescue.client.views;

import com.foodrescue.client.ClientApp;

import javafx.fxml.FXML;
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
    }
}