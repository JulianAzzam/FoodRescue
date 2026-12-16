package com.foodrescue.client;

import javafx.application.Application;
import javafx.application.Platform;
import com.foodrescue.client.views.IncidentView;
import javafx.fxml.FXMLLoader;
import javafx.geometry.Insets;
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
    private final Button incidents = new Button("Open incident management");
    private Stage incidentWindow;
    private final Label status = new Label("Enter the server host and port.");
    private FoodRescueClient client;
    private volatile boolean stopped;

    @Override
    public void start(Stage stage) {
        Label title = new Label("Connect to FoodRescue");
        title.setStyle("-fx-font-size: 24; -fx-font-weight: bold;");
        host.setPromptText("Server host");
        host.setId("serverHost");
        port.setId("serverPort");
        connect.setId("connect");
        incidents.setId("openIncidents");
        port.setPromptText("Server port");
        connect.setDefaultButton(true);
        connect.setMaxWidth(Double.MAX_VALUE);
        connect.setStyle("-fx-background-color: #23764b; -fx-text-fill: white; -fx-padding: 10;");
        connect.setOnAction(event -> connectOrDisconnect());
        status.setWrapText(true);
        incidents.setMaxWidth(Double.MAX_VALUE);
        incidents.setDisable(true);
        incidents.setOnAction(event -> openIncidents(stage));
        VBox form = new VBox(12, title, new Label("Server host"), host,
                new Label("Port"), port, connect, incidents, status);
        form.setPadding(new Insets(28));
        form.setStyle("-fx-font-family: 'Segoe UI'; -fx-font-size: 14; -fx-background-color: #f6f8f6;");
        stage.setTitle("FoodRescue — Server connection");
        stage.setScene(new Scene(form, 400, 414));
        stage.setResizable(false);
        stage.show();
    }

    private void openIncidents(Stage owner) {
        if (incidentWindow != null) {
            incidentWindow.toFront();
            return;
        }
        try {
            var loader = new FXMLLoader(ClientApp.class.getResource("/incident-view.fxml"));
            var window = new Stage();
            window.initOwner(owner);
            window.setTitle("FoodRescue — Incident management");
            double height = Math.min(780, javafx.stage.Screen.getPrimary().getVisualBounds().getHeight() - 55);
            window.setScene(new Scene(loader.load(), 1040, height));
            window.setMinWidth(860);
            window.setMinHeight(550);
            IncidentView view = loader.getController();
            view.setClient(client);
            window.setOnHidden(event -> {
                view.dispose();
                incidentWindow = null;
            });
            incidentWindow = window;
            window.show();
        } catch (IOException failure) {
            status.setText("Could not open incident management.");
            System.getLogger(ClientApp.class.getName()).log(System.Logger.Level.ERROR, "Incident view", failure);
        }
    }

    private void connectOrDisconnect() {
        if (client != null) {
            incidents.setDisable(true);
            if (incidentWindow != null) incidentWindow.close();
            connect.setDisable(true);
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
                        incidents.setDisable(false);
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
                incidents.setDisable(true);
                if (incidentWindow != null) incidentWindow.close();
                client = null;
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
