package com.foodrescue.client.views;

import com.foodrescue.client.FoodRescueClient;
import com.foodrescue.common.communication.Response;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.VBox;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

public final class TransportDonationView extends VBox {
    private final TextField donationId = new TextField();
    private final TextField organizationId = new TextField();
    private final Label status = new Label();

    public TransportDonationView(FoodRescueClient client, boolean restaurant) {
        super(10);
        setPadding(new Insets(24));
        setPrefWidth(440);
        status.setWrapText(true);
        getChildren().addAll(new Label("Donation ID"), donationId);
        if (restaurant) {
            getChildren().addAll(new Label("Receiving organization ID"), organizationId,
                    action("Offer restaurant delivery",
                            id -> client.offerRestaurantDelivery(id, UUID.fromString(organizationId.getText().trim()))),
                    action("Publish for volunteer delivery", client::publishForVolunteerDelivery));
        } else {
            getChildren().add(action("Accept open assignment", client::acceptOpenAssignment));
        }
        getChildren().addAll(action(restaurant ? "Confirm departure" : "Confirm pickup", client::confirmDonationPickup),
                action("Confirm arrival", client::confirmDonationArrival), status);
    }

    private Button action(String label, Function<UUID, CompletableFuture<Response>> submit) {
        Button button = new Button(label);
        button.setOnAction(event -> {
            try {
                var response = submit.apply(UUID.fromString(donationId.getText().trim()));
                setDisable(true);
                status.setText("Contacting the server…");
                response.whenComplete((result, failure) -> Platform.runLater(() -> {
                    setDisable(false);
                    if (failure != null) {
                        status.setText("Could not reach the server. Try again.");
                    } else {
                        status.setText(result.isSuccess()
                                ? "Current donation status: " + result.getPayload() : result.getError());
                    }
                }));
            } catch (IllegalArgumentException failure) {
                status.setText("Enter valid IDs for this action.");
            }
        });
        return button;
    }
}
