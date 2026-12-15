package com.foodrescue.client;

import javafx.application.Application;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import com.foodrescue.client.views.DonationViews;
import javafx.scene.control.ComboBox;
import java.util.UUID;

import java.io.IOException;

public class ClientApp extends Application {
    private final TextField host = new TextField(System.getenv().getOrDefault("SERVER_HOST", "localhost"));
    private final TextField port = new TextField(System.getenv().getOrDefault("SERVER_PORT", "3000"));
    private final Button connect = new Button("Connect");
    private final Label status = new Label("Enter the server host and port.");
    private FoodRescueClient client;
    private final Button donations = new Button("Open donations");
    private final TextField accountId = new TextField();
    private final ComboBox<String> role = new ComboBox<>();
    private Stage donationWindow;
    private volatile boolean stopped;

    @Override
    public void start(Stage stage) {
        Label title = new Label("Connect to FoodRescue");
        title.setStyle("-fx-font-size: 24; -fx-font-weight: bold;");
        host.setPromptText("Server host");
        port.setPromptText("Server port");
        connect.setDefaultButton(true);
        connect.setMaxWidth(Double.MAX_VALUE);
        connect.setStyle("-fx-background-color: #23764b; -fx-text-fill: white; -fx-padding: 10;");
        connect.setOnAction(event -> connectOrDisconnect());
        status.setWrapText(true);
        role.getItems().setAll("Restaurant", "Organization");
        role.getSelectionModel().selectFirst();
        role.setMaxWidth(Double.MAX_VALUE);
        accountId.setPromptText("Approved account UUID");
        donations.setDisable(true);
        donations.setMaxWidth(Double.MAX_VALUE);
        donations.setOnAction(event -> openDonations(stage));
        VBox form = new VBox(12, title, new Label("Server host"), host,
                new Label("Port"), port, connect, status, new javafx.scene.control.Separator(),
                new Label("Development access • approved accounts"), role, accountId, donations);
        form.setPadding(new Insets(28));
        form.setStyle("-fx-font-family: 'Segoe UI'; -fx-font-size: 14; -fx-background-color: #f6f8f6;");
        stage.setTitle("FoodRescue — Server connection");
        stage.setScene(new Scene(form, 436, 520));
        stage.setResizable(false);
        stage.show();
    }

    private void openDonations(Stage owner) {
        if (client == null || !client.isConnected()) return;
        try {
            UUID id = UUID.fromString(accountId.getText().strip());
            var api = new DonationClient(client);
            var view = role.getSelectionModel().getSelectedIndex() == 0
                    ? DonationViews.restaurant(api, id) : DonationViews.organization(api, id);
            donationWindow = new Stage();
            donationWindow.initOwner(owner);
            donationWindow.setTitle("FoodRescue • " + role.getValue());
            donationWindow.setScene(new Scene(view, 1040, 720));
            donationWindow.setMinWidth(900);
            donationWindow.setMinHeight(550);
            donationWindow.setOnHidden(event -> {
                donationWindow = null;
                donations.setDisable(client == null || !client.isConnected());
            });
            donations.setDisable(true);
            donationWindow.show();
        } catch (IllegalArgumentException invalid) {
            status.setText("Enter a valid account UUID.");
        } catch (IOException failure) {
            status.setText("Could not load the donation screen.");
            System.getLogger(ClientApp.class.getName()).log(System.Logger.Level.ERROR, "FXML load failed", failure);
        }
    }

    private void connectOrDisconnect() {
        if (client != null) {
            connect.setDisable(true);
            status.setText("Disconnecting…");
            FoodRescueClient current = client;
            donations.setDisable(true);
            background(() -> close(current));
            return;
        }
        String serverHost = host.getText().trim();
        int serverPort;
        try {
            serverPort = Integer.parseInt(port.getText().trim());
            if (serverHost.isEmpty() || serverPort < 1 || serverPort > 65535) {
                throw new IllegalArgumentException();
            }
        } catch (IllegalArgumentException failure) {
            status.setText("Enter a server host and a port from 1 to 65535.");
            return;
        }
        FoodRescueClient candidate = new FoodRescueClient(serverHost, serverPort) {
            @Override
            protected void connectionClosed() {
                super.connectionClosed();
                disconnected(this, "Disconnected.");
            }

            @Override
            protected void connectionException(Exception failure) {
                super.connectionException(failure);
                disconnected(this, "Connection lost. Check the server and try again.");
            }
        };
        client = candidate;
        host.setDisable(true);
        port.setDisable(true);
        connect.setDisable(true);
        status.setText("Connecting…");
        background(() -> {
            try {
                candidate.connect();
                if (stopped) {
                    close(candidate);
                    return;
                }
                Platform.runLater(() -> {
                    if (client == candidate && candidate.isConnected()) {
                        connect.setText("Disconnect");
                        donations.setDisable(false);
                        connect.setDisable(false);
                        status.setText("Connected to " + serverHost + ":" + serverPort);
                    }
                });
            } catch (IOException failure) {
                disconnected(candidate, "Could not connect. Check the host, port and server.");
                close(candidate);
            }
        });
    }

    private void disconnected(FoodRescueClient source, String message) {
        Platform.runLater(() -> {
            if (!stopped && client == source) {
                client = null;
                if (donationWindow != null) donationWindow.close();
                donations.setDisable(true);
                host.setDisable(false);
                port.setDisable(false);
                connect.setText("Connect");
                connect.setDisable(false);
                status.setText(message);
            }
        });
    }

    @Override
    public void stop() {
        stopped = true;
        FoodRescueClient current = client;
        if (current != null) {
            background(() -> close(current));
        }
    }

    private static void close(FoodRescueClient connection) {
        try {
            connection.close();
        } catch (IOException failure) {
            System.getLogger(ClientApp.class.getName()).log(
                    System.Logger.Level.WARNING, "Could not close the server connection.");
        }
    }

    private static void background(Runnable operation) {
        Thread worker = new Thread(operation, "foodrescue-connection");
        worker.setDaemon(true);
        worker.start();
    }

    public static void main(String[] args) {
        launch(args);
    }
}
