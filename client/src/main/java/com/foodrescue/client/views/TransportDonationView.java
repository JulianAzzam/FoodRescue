package com.foodrescue.client.views;

import com.foodrescue.client.DonationClient;
import com.foodrescue.common.communication.DeliveryWorkspace.Contact;
import com.foodrescue.common.communication.DeliveryWorkspace.Job;
import com.foodrescue.common.communication.Response;
import com.foodrescue.common.enums.UserRole;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;
import javafx.scene.layout.Priority;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

import static com.foodrescue.common.enums.AssignmentMode.*;
import static com.foodrescue.common.enums.DonationStatus.*;
import static com.foodrescue.common.enums.UserRole.*;

public final class TransportDonationView extends VBox {
    private final DonationClient client;
    private final UserRole role;
    private final ListView<Job> jobs = new ListView<>();
    private final VBox actions = new VBox(10);
    private final Label status = new Label();
    private List<Contact> contacts = List.of();

    public TransportDonationView(DonationClient client, UserRole role) {
        super(12);
        this.client = client;
        this.role = role;
        setPadding(new Insets(24));
        setStyle("-fx-font-family: 'Segoe UI'; -fx-font-size: 14; -fx-background-color: #f1f5f2; -fx-accent: #18755c;");
        Label title = new Label(role == ORGANIZATION ? "Reservations and deliveries" : "Deliveries");
        title.setStyle("-fx-font-size: 24; -fx-font-weight: bold;");
        Button refresh = new Button("Refresh");
        refresh.setOnAction(event -> load(""));
        jobs.setPlaceholder(new Label("No active deliveries. Refresh to check again."));
        jobs.setCellFactory(list -> new ListCell<>() {
            @Override protected void updateItem(Job job, boolean empty) {
                super.updateItem(job, empty);
                setText(empty ? null : Objects.toString(job.pickup(), "Pickup") + " → "
                        + Objects.toString(job.destination(), "Destination pending") + "    •    "
                        + job.status().name().replace('_', ' ') + "    •    Pickup by "
                        + (job.latestPickup() == null ? "—" : DonationViews.TIME.format(job.latestPickup()))
                        + "    •    " + job.id().toString().substring(0, 8));
            }
        });
        jobs.getSelectionModel().selectedItemProperty().addListener((obs, old, job) -> select(job));
        VBox.setVgrow(jobs, Priority.ALWAYS);
        status.setWrapText(true);
        getChildren().addAll(title, refresh, jobs, actions, status);
        load("");
    }

    private void load(String message) {
        setDisable(true);
        Job previous = jobs.getSelectionModel().getSelectedItem();
        status.setText("Loading deliveries…");
        client.workspace().whenCompleteAsync((data, error) -> {
            setDisable(false);
            if (error != null) {
                jobs.getItems().clear();
                status.setText(message + " Could not load deliveries. Refresh to retry.");
                return;
            }
            contacts = data.contacts();
            jobs.getSelectionModel().clearSelection();
            jobs.getItems().setAll(data.jobs());
            if (!data.jobs().isEmpty()) {
                jobs.getSelectionModel().select(data.jobs().stream()
                        .filter(job -> previous != null && previous.id().equals(job.id()))
                        .findFirst().orElse(data.jobs().getFirst()));
            }
            status.setText(message);
        }, Platform::runLater);
    }

    private void select(Job job) {
        actions.getChildren().clear();
        if (job == null) return;
        var id = job.id();
        boolean restaurantDelivery = job.mode() == RESTAURANT_DELIVER;
        boolean confirming = job.status() == IN_TRANSIT || job.status() == AWAITING_CONFIRMATION;
        if (role == ORGANIZATION) {
            if (job.status() == PENDING_ASSIGNMENT) {
                if (restaurantDelivery) {
                    action("Accept restaurant delivery", () -> client.acceptRestaurantDelivery(id));
                } else if (job.mode() == ORGANIZATION_VOLUNTEER) {
                    var member = choose("Select a member");
                    action("Assign volunteer", () -> client.assignDirectVolunteer(id, member.getValue().id()))
                            .disableProperty().bind(member.valueProperty().isNull());
                } else {
                    actions.getChildren().add(new Label("Waiting for a volunteer."));
                }
            }
            if (job.status() == PENDING_ASSIGNMENT || job.status() == RESERVED) {
                action("Cancel reservation", () -> client.cancelDonationReservation(id));
            }
            if (confirming && !job.received()) action("Confirm receipt", () -> client.confirmDonationReceipt(id));
        } else if (role == RESTAURANT && job.status() == AVAILABLE) {
            var org = choose("Select a receiving organization");
            action("Offer restaurant delivery", () -> client.offerRestaurantDelivery(id, org.getValue().id()))
                    .disableProperty().bind(org.valueProperty().isNull());
            if (restaurantDelivery) {
                action("Publish for volunteer delivery", () -> client.publishForVolunteerDelivery(id));
            }
        } else if (role == VOLUNTEER && job.status() == PENDING_ASSIGNMENT) {
            action("Accept open assignment", () -> client.acceptOpenAssignment(id));
        } else if (role == VOLUNTEER || restaurantDelivery) {
            if (job.status() == RESERVED) {
                action(restaurantDelivery ? "Confirm departure" : "Confirm pickup", () -> client.confirmDonationPickup(id));
            }
            if (confirming && !job.arrived()) action("Confirm arrival", () -> client.confirmDonationArrival(id));
        }
        if (actions.getChildren().isEmpty()) {
            actions.getChildren().add(new Label("Waiting for the other participant. Refresh to check for updates."));
        }
    }

    private ComboBox<Contact> choose(String prompt) {
        ComboBox<Contact> box = new ComboBox<>();
        box.getItems().setAll(contacts);
        box.setPromptText(contacts.isEmpty() ? "No approved accounts available" : prompt);
        box.setPrefWidth(360);
        box.setConverter(new javafx.util.StringConverter<>() {
            @Override public String toString(Contact value) {
                return value == null ? "" : value.name() + " • " + value.id().toString().substring(0, 8);
            }
            @Override public Contact fromString(String text) { throw new UnsupportedOperationException(); }
        });
        actions.getChildren().add(box);
        return box;
    }

    private Button action(String label, Supplier<CompletableFuture<Response>> submit) {
        Button button = new Button(label);
        button.setOnAction(event -> {
            setDisable(true);
            status.setText("Contacting the server…");
            submit.get().whenCompleteAsync((result, failure) -> {
                if (failure != null) load("Connection failed. Check the current status before retrying.");
                else load(result.isSuccess() ? "Donation status: " + result.getPayload() : result.getError());
            }, Platform::runLater);
        });
        actions.getChildren().add(button);
        return button;
    }
}
