package com.foodrescue.client.views;

import com.foodrescue.client.ClientApp;
import com.foodrescue.common.communication.Request;
import com.foodrescue.common.communication.RequestType;
import com.foodrescue.common.communication.Response;
import com.foodrescue.common.communication.LoginRequest;
import com.foodrescue.common.communication.LoginResponse;
import com.foodrescue.common.enums.UserRole;

import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.control.Button;
import javafx.scene.control.Label;

public class LoginView {

    private ClientApp app;

    @FXML private TextField emailField;
    @FXML private PasswordField passwordField;
    @FXML private Button loginButton;
    @FXML private Label statusLabel;
    @FXML private Button registerButton;

    public void initialize() {
    }

    public void setApp(ClientApp app) {
        this.app = app;
    }

    @FXML
    public void handleOpenRegistration() {
        app.showRegistrationView();
    }

    @FXML
    public void handleLogin() {
        String email = emailField.getText().strip();
        String password = passwordField.getText();

        if (email.isBlank() || password.isBlank()) {
            statusLabel.setText("Please enter your email and password.");
            return;
        }

        Request request = new Request(
                RequestType.LOGIN,
                new LoginRequest(email, password)
        );

        loginButton.setDisable(true);
        registerButton.setDisable(true);
        statusLabel.setText("Logging in...");

        app.getClient().send(request)
                .whenComplete((response, failure) ->
                        Platform.runLater(() -> {
                            loginButton.setDisable(false);
                            registerButton.setDisable(false);

                            if (failure != null) {
                                statusLabel.setText(
                                        "Could not communicate with the server."
                                );
                                return;
                            }

                            handleLoginResponse(response);
                        })
                );
    }

    private void handleLoginResponse(Response response) {
        if (!response.isSuccess()) {
            statusLabel.setText(response.getError());
            return;
        }

        if (!(response.getPayload() instanceof LoginResponse login)) {
            statusLabel.setText("Invalid response from server.");
            return;
        }

        app.setCurrentSession(login);
        passwordField.clear();

        if (login.getRole() == UserRole.ADMIN) {
            app.showAdminView();
            return;
        }

        statusLabel.setText(
                "Welcome, " + login.getName() + " (" + login.getRole() + ")"
        );

        emailField.setDisable(true);
        passwordField.setDisable(true);
        registerButton.setDisable(true);

        loginButton.setText("Logout");
        loginButton.setOnAction(event -> app.logout());
        loginButton.setDisable(false);
    }
}