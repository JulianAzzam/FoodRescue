package com.foodrescue.client;

import com.foodrescue.client.views.OrganizationDonationView;
import com.foodrescue.client.views.TransportDonationView;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

import java.io.IOException;

public class ClientApp extends Application {
    private final TextField host = new TextField(System.getenv().getOrDefault("SERVER_HOST", "localhost"));
    private final TextField port = new TextField(System.getenv().getOrDefault("SERVER_PORT", "3000"));
    private final Button connect = new Button("Connect");
    private final Button directAssignment = new Button("Organization donations");
    private final Button volunteerDelivery = new Button("Volunteer delivery");
    private final Button restaurantDelivery = new Button("Restaurant delivery");
    private final Label status = new Label("Enter the server host and port.");
    private FoodRescueClient client;
    private Stage assignmentWindow;
    private Stage transportWindow;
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
        setDonationActionsEnabled(false);
        directAssignment.setOnAction(event -> openDirectAssignment(stage));
        volunteerDelivery.setOnAction(event -> openTransportDelivery(stage, false));
        restaurantDelivery.setOnAction(event -> openTransportDelivery(stage, true));
        status.setWrapText(true);
        VBox form = new VBox(12, title, new Label("Server host"), host,
                new Label("Port"), port, connect, directAssignment, volunteerDelivery, restaurantDelivery, status);
        form.setPadding(new Insets(28));
        form.setStyle("-fx-font-family: 'Segoe UI'; -fx-font-size: 14; -fx-background-color: #f6f8f6;");
        stage.setTitle("FoodRescue — Server connection");
        stage.setScene(new Scene(form, 400, 460));
        stage.setResizable(false);
        stage.show();
    }

    private void openDirectAssignment(Stage owner) {
        if (assignmentWindow != null) {
            assignmentWindow.toFront();
            return;
        }
        FXMLLoader loader = new FXMLLoader(getClass().getResource("/organization-donation-view.fxml"));
        try {
            Scene scene = new Scene(loader.load());
            OrganizationDonationView controller = loader.getController();
            controller.setClient(client);
            Stage window = new Stage();
            window.initOwner(owner);
            window.setTitle("FoodRescue — Organization donations");
            window.setScene(scene);
            window.setOnHidden(event -> assignmentWindow = null);
            assignmentWindow = window;
            window.show();
        } catch (IOException failure) {
            status.setText("Could not open the direct assignment screen.");
        }
    }

    private void openTransportDelivery(Stage owner, boolean restaurant) {
        if (transportWindow != null) {
            transportWindow.close();
        }
        Stage window = new Stage();
        window.initOwner(owner);
        window.setTitle(restaurant ? "FoodRescue — Restaurant delivery" : "FoodRescue — Volunteer delivery");
        window.setScene(new Scene(new TransportDonationView(client, restaurant)));
        window.setOnHidden(event -> transportWindow = null);
        transportWindow = window;
        window.show();
    }

    private void setDonationActionsEnabled(boolean enabled) {
        directAssignment.setDisable(!enabled);
        volunteerDelivery.setDisable(!enabled);
        restaurantDelivery.setDisable(!enabled);
    }

    private void connectOrDisconnect() {
        if (client != null) {
            connect.setDisable(true);
            setDonationActionsEnabled(false);
            status.setText("Disconnecting…");
            FoodRescueClient current = client;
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
                        connect.setDisable(false);
                        setDonationActionsEnabled(true);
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
                setDonationActionsEnabled(false);
                if (assignmentWindow != null) {
                    assignmentWindow.close();
                }
                if (transportWindow != null) {
                    transportWindow.close();
                }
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
