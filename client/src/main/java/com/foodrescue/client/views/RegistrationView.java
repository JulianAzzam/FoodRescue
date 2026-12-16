package com.foodrescue.client.views;

import com.foodrescue.client.ClientApp;
import com.foodrescue.common.Address;
import com.foodrescue.common.RegistrationForm;
import com.foodrescue.common.communication.Request;
import com.foodrescue.common.communication.RequestType;
import com.foodrescue.common.communication.Response;
import com.foodrescue.common.communication.RegistrationResponse;
import com.foodrescue.common.enums.AccountStatus;

import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.scene.control.*;

import java.time.LocalDateTime;
import java.util.Locale;

public class RegistrationView {

    private ClientApp app;

    @FXML private TextField nameField;
    @FXML private TextField emailField;
    @FXML private PasswordField passwordField;
    @FXML private TextField phoneField;

    @FXML private ComboBox<String> roleComboBox;
    @FXML private TextField organizationCodeField;

    @FXML private TextField streetField;
    @FXML private TextField cityField;
    @FXML private TextField regionField;
    @FXML private TextField postalCodeField;
    @FXML private TextField countryField;

    @FXML private Button registerButton;
    @FXML private Label statusLabel;
    @FXML private Button backButton;

    public void setApp(ClientApp app) {
        this.app = app;
    }

    @FXML
    public void initialize() {
        roleComboBox.getItems().setAll(
                "Restaurant",
                "Organization",
                "Volunteer"
        );

        roleComboBox.valueProperty().addListener(
                (observable, oldValue, newValue) -> {
                    boolean isVolunteer = "Volunteer".equals(newValue);

                    organizationCodeField.setVisible(isVolunteer);
                    organizationCodeField.setManaged(isVolunteer);

                    if (!isVolunteer) {
                        organizationCodeField.clear();
                    }
                }
        );
    }

    @FXML
    public void handleBackToLogin() {
        app.showLoginView();
    }

    private RegistrationForm collectForm() {
        String role = roleComboBox.getValue();

        if (role == null) {
            throw new IllegalArgumentException(
                    "Please select an account type."
            );
        }

        Address address = new Address(
                streetField.getText().strip(),
                cityField.getText().strip(),
                regionField.getText().strip(),
                postalCodeField.getText().strip(),
                countryField.getText().strip()
        );

        String organizationCode =
                organizationCodeField.getText().strip();

        return new RegistrationForm(
                emailField.getText().strip(),
                passwordField.getText(),
                nameField.getText().strip(),
                phoneField.getText().strip(),
                address,
                role.toUpperCase(Locale.ROOT),
                organizationCode.isBlank() ? null : organizationCode,
                LocalDateTime.now()
        );
    }

    private void validateForm(RegistrationForm form) {
        if (!form.validate()) {
            throw new IllegalArgumentException(
                    "Please complete all required account fields."
            );
        }

        if (streetField.getText().isBlank()
                || cityField.getText().isBlank()
                || countryField.getText().isBlank()) {
            throw new IllegalArgumentException(
                    "Please enter your street, city and country."
            );
        }
    }

    @FXML
    public void handleRegister() {
        RegistrationForm form;

        try {
            form = collectForm();
            validateForm(form);
        } catch (IllegalArgumentException failure) {
            statusLabel.setText(failure.getMessage());
            return;
        }

        Request request = new Request(
                RequestType.REGISTER,
                form
        );

        registerButton.setDisable(true);
        backButton.setDisable(true);
        statusLabel.setText("Submitting registration...");

        app.getClient().send(request)
                .whenComplete((response, failure) ->
                        Platform.runLater(() -> {
                            registerButton.setDisable(false);
                            backButton.setDisable(false);
                            backButton.setDisable(false);

                            if (failure != null) {
                                statusLabel.setText(
                                        "Could not communicate with the server."
                                );
                                return;
                            }

                            handleRegistrationResponse(response);
                        })
                );
    }

    private void handleRegistrationResponse(Response response) {
        if (!response.isSuccess()) {
            statusLabel.setText(response.getError());
            return;
        }

        if (!(response.getPayload() instanceof RegistrationResponse registration)) {
            statusLabel.setText("Invalid response from server.");
            return;
        }

        if (registration.getStatus() == AccountStatus.IN_PROGRESS) {
            statusLabel.setText(
                    "Registration successful! Your account is awaiting "
                            + "administrator approval."
            );

            passwordField.clear();
            registerButton.setDisable(true);
        } else {
            statusLabel.setText("Unexpected registration status.");
        }
    }
}