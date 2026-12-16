package com.foodrescue.client.views;

import com.foodrescue.common.enums.UserRole;
import javafx.fxml.FXML;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import com.foodrescue.client.ClientApp;
import com.foodrescue.common.communication.Request;
import com.foodrescue.common.communication.RequestType;
import com.foodrescue.common.communication.Response;
import com.foodrescue.common.communication.LoginRequest;
import javafx.application.Platform;
import com.foodrescue.common.communication.LoginResponse;

public class LoginView {
    @FXML private TextField emailField;
    @FXML private PasswordField passwordField;
    @FXML private Button loginButton;
    @FXML private Label statusLabel;

    public void initialize() { }
    @FXML
    public void handleOpenRegistration() {
        app.showRegistrationView();
    }

    private ClientApp app;

    public void setApp(ClientApp app) {
        this.app = app;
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
        statusLabel.setText("Logging in...");

        app.getClient().send(request)
                .whenComplete((response, failure) ->
                        Platform.runLater(() -> {
                            loginButton.setDisable(false);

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

        loginButton.setDisable(true);
    }
}
