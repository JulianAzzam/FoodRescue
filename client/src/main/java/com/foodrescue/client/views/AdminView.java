package com.foodrescue.client.views;

import com.foodrescue.client.ClientApp;
import com.foodrescue.common.communication.RegistrationSummary;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.beans.property.SimpleStringProperty;
import java.time.format.DateTimeFormatter;
import com.foodrescue.common.communication.AuthenticatedPayload;
import com.foodrescue.common.communication.Request;
import com.foodrescue.common.communication.RequestType;
import com.foodrescue.common.communication.Response;
import com.foodrescue.common.Address;
import javafx.application.Platform;
import com.foodrescue.common.communication.RejectRegistrationRequest;
import java.util.Optional;
import java.util.ArrayList;
import java.util.List;

public class AdminView {

    private ClientApp app;

    @FXML private TableView<RegistrationSummary> registrationTable;

    @FXML private TableColumn<RegistrationSummary, String> nameColumn;
    @FXML private TableColumn<RegistrationSummary, String> emailColumn;
    @FXML private TableColumn<RegistrationSummary, String> roleColumn;
    @FXML private TableColumn<RegistrationSummary, String> phoneColumn;
    @FXML private TableColumn<RegistrationSummary, String> submittedAtColumn;

    @FXML private Button refreshButton;
    @FXML private Button detailsButton;
    @FXML private Button approveButton;
    @FXML private Button rejectButton;
    @FXML private Button logoutButton;
    @FXML private Label statusLabel;

    public void setApp(ClientApp app) {
        this.app = app;
    }

    @FXML
    public void initialize() {
        DateTimeFormatter formatter =
                DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

        nameColumn.setCellValueFactory(cell ->
                new SimpleStringProperty(
                        cell.getValue().getName()
                )
        );

        emailColumn.setCellValueFactory(cell ->
                new SimpleStringProperty(
                        cell.getValue().getEmail()
                )
        );

        roleColumn.setCellValueFactory(cell ->
                new SimpleStringProperty(
                        cell.getValue().getRole().toString()
                )
        );

        phoneColumn.setCellValueFactory(cell ->
                new SimpleStringProperty(
                        cell.getValue().getPhoneNumber()
                )
        );

        submittedAtColumn.setCellValueFactory(cell ->
                new SimpleStringProperty(
                        cell.getValue().getSubmittedAt().format(formatter)
                )
        );

        registrationTable.getSelectionModel()
                .setSelectionMode(SelectionMode.SINGLE);

        registrationTable.getSelectionModel()
                .selectedItemProperty()
                .addListener((observable, oldValue, newValue) ->
                        updateActionButtons()
                );
        registrationTable.setColumnResizePolicy(
                TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN
        );
        updateActionButtons();
    }

    @FXML
    public void handleApproveRegistration() {
        RegistrationSummary selected =
                registrationTable.getSelectionModel().getSelectedItem();

        if (selected == null) {
            return;
        }

        if (app.getCurrentSession() == null) {
            statusLabel.setText("No active session.");
            return;
        }

        Alert confirmation = new Alert(Alert.AlertType.CONFIRMATION);

        confirmation.initOwner(registrationTable.getScene().getWindow());
        confirmation.setTitle("Approve Registration");
        confirmation.setHeaderText("Approve " + selected.getName() + "?");
        confirmation.setContentText(
                "This user will be able to log in after approval."
        );

        if (confirmation.showAndWait().orElse(ButtonType.CANCEL)
                != ButtonType.OK) {
            return;
        }

        AuthenticatedPayload payload = new AuthenticatedPayload(
                app.getCurrentSession().getSessionId(),
                selected.getUserId()
        );

        Request request = new Request(
                RequestType.APPROVE_REGISTRATION,
                payload
        );

        submitRegistrationDecision(request, "Registration approved.");
    }

    private void submitRegistrationDecision(
            Request request,
            String successMessage
    ) {
        setDecisionInProgress(true);

        statusLabel.setText("Processing registration request...");

        app.getClient().send(request)
                .whenComplete((response, failure) ->
                        Platform.runLater(() -> {
                            setDecisionInProgress(false);

                            if (failure != null) {
                                statusLabel.setText(
                                        "Could not communicate with the server."
                                );
                                return;
                            }

                            if (!response.isSuccess()) {
                                statusLabel.setText(response.getError());
                                return;
                            }

                            Alert result = new Alert(
                                    Alert.AlertType.INFORMATION
                            );

                            result.initOwner(
                                    registrationTable.getScene().getWindow()
                            );
                            result.setTitle("Registration Decision");
                            result.setHeaderText(null);
                            result.setContentText(successMessage);
                            result.showAndWait();

                            handleRefresh();
                        })
                );
    }

    private void setDecisionInProgress(boolean inProgress) {
        refreshButton.setDisable(inProgress);
        registrationTable.setDisable(inProgress);
        logoutButton.setDisable(inProgress);

        if (inProgress) {
            detailsButton.setDisable(true);
            approveButton.setDisable(true);
            rejectButton.setDisable(true);
        } else {
            updateActionButtons();
        }
    }

    @FXML
    public void handleRejectRegistration() {
        RegistrationSummary selected =
                registrationTable.getSelectionModel().getSelectedItem();

        if (selected == null) {
            return;
        }

        if (app.getCurrentSession() == null) {
            statusLabel.setText("No active session.");
            return;
        }

        TextInputDialog dialog = new TextInputDialog();

        dialog.initOwner(registrationTable.getScene().getWindow());
        dialog.setTitle("Reject Registration");
        dialog.setHeaderText("Reject " + selected.getName() + "?");
        dialog.setContentText("Rejection reason:");

        dialog.getDialogPane().setPrefWidth(450);

        Optional<String> result = dialog.showAndWait();

        if (result.isEmpty()) {
            return;
        }

        String reason = result.get().strip();

        if (reason.isBlank()) {
            statusLabel.setText("A rejection reason is required.");
            return;
        }

        RejectRegistrationRequest rejection =
                new RejectRegistrationRequest(
                        selected.getUserId(),
                        reason
                );

        AuthenticatedPayload payload = new AuthenticatedPayload(
                app.getCurrentSession().getSessionId(),
                rejection
        );

        Request request = new Request(
                RequestType.REJECT_REGISTRATION,
                payload
        );

        submitRegistrationDecision(request, "Registration rejected.");
    }

    @FXML
    public void handleRequestInformation() {
        RegistrationSummary selected =
                registrationTable.getSelectionModel().getSelectedItem();

        if (selected == null) {
            return;
        }

        DateTimeFormatter formatter =
                DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

        String details = """
            Name: %s
            Email: %s
            Phone: %s
            Account type: %s
            Submitted at: %s
            User ID: %s

            Address:
            %s
            """.formatted(
                selected.getName(),
                selected.getEmail(),
                selected.getPhoneNumber(),
                selected.getRole(),
                selected.getSubmittedAt().format(formatter),
                selected.getUserId(),
                formatAddress(selected.getAddress())
        );

        Alert dialog = new Alert(Alert.AlertType.INFORMATION);

        dialog.initOwner(registrationTable.getScene().getWindow());
        dialog.setTitle("Registration Details");
        dialog.setHeaderText(selected.getName());
        dialog.setContentText(details);
        dialog.getDialogPane().setPrefWidth(500);

        dialog.showAndWait();
    }

    private String formatAddress(Address address) {
        if (address == null) {
            return "No address provided.";
        }

        return """
            Street: %s
            City: %s
            Region: %s
            Postal code: %s
            Country: %s
            """.formatted(
                address.getStreet(),
                address.getCity(),
                address.getStateOrRegion(),
                address.getPostalCode(),
                address.getCountry()
        );
    }

    @FXML
    public void handleRefresh() {
        if (app.getCurrentSession() == null) {
            statusLabel.setText("No active session.");
            return;
        }

        AuthenticatedPayload payload = new AuthenticatedPayload(
                app.getCurrentSession().getSessionId(),
                null
        );

        Request request = new Request(
                RequestType.GET_REGISTRATION_REQUESTS,
                payload
        );

        registrationTable.getSelectionModel().clearSelection();
        refreshButton.setDisable(true);
        registrationTable.setDisable(true);
        logoutButton.setDisable(true);

        statusLabel.setText("Loading registration requests...");

        app.getClient().send(request)
                .whenComplete((response, failure) ->
                        Platform.runLater(() -> {
                            refreshButton.setDisable(false);
                            registrationTable.setDisable(false);
                            logoutButton.setDisable(false);

                            if (failure != null) {
                                statusLabel.setText(
                                        "Could not communicate with the server."
                                );
                                return;
                            }

                            handlePendingRegistrationsResponse(response);
                        })
                );
    }

    private void handlePendingRegistrationsResponse(Response response) {
        if (!response.isSuccess()) {
            statusLabel.setText(response.getError());
            return;
        }

        if (!(response.getPayload() instanceof List<?> items)) {
            statusLabel.setText("Invalid response from server.");
            return;
        }

        List<RegistrationSummary> pendingRegistrations =
                new ArrayList<>();

        for (Object item : items) {
            if (!(item instanceof RegistrationSummary registration)) {
                statusLabel.setText("Invalid registration data.");
                return;
            }

            pendingRegistrations.add(registration);
        }

        registrationTable.getItems().setAll(pendingRegistrations);

        statusLabel.setText(
                "Pending registration requests: "
                        + pendingRegistrations.size()
        );

        updateActionButtons();
    }

    @FXML
    public void handleIncidents() {
        app.openIncidents();
    }

    @FXML
    public void handleLogout() {
        app.logout();
    }

    private void updateActionButtons() {
        boolean noSelection =
                registrationTable.getSelectionModel()
                        .getSelectedItem() == null;

        detailsButton.setDisable(noSelection);
        approveButton.setDisable(noSelection);
        rejectButton.setDisable(noSelection);
    }

}