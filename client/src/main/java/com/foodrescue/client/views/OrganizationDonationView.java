package com.foodrescue.client.views;

import com.foodrescue.client.FoodRescueClient;
import com.foodrescue.common.communication.Response;
import com.foodrescue.common.enums.DonationStatus;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.VBox;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public class OrganizationDonationView {
    @FXML private VBox form;
    @FXML private TextField donationId;
    @FXML private TextField volunteerId;
    @FXML private Label status;
    private FoodRescueClient client;

    public void setClient(FoodRescueClient client) {
        this.client = client;
    }

    @FXML
    private void handleClaimDonation() {
        try {
            submit(client.requestDirectReservation(UUID.fromString(donationId.getText().trim())),
                    DonationStatus.PENDING_ASSIGNMENT, "Donation held for direct assignment.");
        } catch (IllegalArgumentException failure) {
            status.setText("Enter a valid donation ID.");
        }
    }

    @FXML
    private void handleRequestOpenReservation() {
        try {
            submit(client.requestOpenReservation(UUID.fromString(donationId.getText().trim())),
                    DonationStatus.PENDING_ASSIGNMENT, "Donation held for open volunteer assignment.");
        } catch (IllegalArgumentException failure) {
            status.setText("Enter a valid donation ID.");
        }
    }

    @FXML
    private void handleAcceptRestaurantDelivery() {
        try {
            submit(client.acceptRestaurantDelivery(UUID.fromString(donationId.getText().trim())),
                    DonationStatus.RESERVED, "Restaurant delivery accepted. The donation is reserved.");
        } catch (IllegalArgumentException failure) {
            status.setText("Enter a valid donation ID.");
        }
    }

    @FXML
    private void handleConfirmReceipt() {
        try {
            submit(client.confirmDonationReceipt(UUID.fromString(donationId.getText().trim())),
                    DonationStatus.DELIVERED, "Receipt confirmed. The donation is delivered.");
        } catch (IllegalArgumentException failure) {
            status.setText("Enter a valid donation ID.");
        }
    }

    @FXML
    private void handleCancelReservation() {
        try {
            submit(client.cancelDonationReservation(UUID.fromString(donationId.getText().trim())),
                    DonationStatus.AVAILABLE, "Reservation cancelled. The donation is available again.");
        } catch (IllegalArgumentException failure) {
            status.setText("Enter a valid donation ID.");
        }
    }

    @FXML
    private void handleAssignVolunteer() {
        try {
            submit(client.assignDirectVolunteer(UUID.fromString(donationId.getText().trim()),
                            UUID.fromString(volunteerId.getText().trim())),
                    DonationStatus.RESERVED, "Volunteer assigned. The donation is reserved.");
        } catch (IllegalArgumentException failure) {
            status.setText("Enter valid donation and volunteer IDs.");
        }
    }

    private void submit(CompletableFuture<Response> request, DonationStatus expected, String message) {
        form.setDisable(true);
        status.setText("Contacting the server…");
        request.whenComplete((response, failure) -> Platform.runLater(() -> {
            form.setDisable(false);
            if (failure != null) {
                status.setText("Could not reach the server. Try again.");
            } else if (!response.isSuccess()) {
                status.setText(response.getError());
            } else {
                status.setText(response.getPayload() == expected ? message
                        : "Current donation status: " + response.getPayload());
            }
        }));
    }
}
