package com.foodrescue.client;
import javafx.application.Application;
import javafx.application.Platform;
import com.foodrescue.client.views.IncidentView;
import javafx.geometry.Insets;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import com.foodrescue.client.views.DonationViews;

import java.io.IOException;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import com.foodrescue.client.views.LoginView;
import com.foodrescue.common.communication.LoginResponse;
import com.foodrescue.client.views.RegistrationView;
import com.foodrescue.client.views.AdminView;
import com.foodrescue.common.communication.AuthenticatedPayload;
import com.foodrescue.common.communication.Request;
import com.foodrescue.common.communication.RequestType;
import javafx.scene.control.Alert;
import com.foodrescue.client.views.DashboardView;
import com.foodrescue.client.views.MenuView;

public class ClientApp extends Application {
    private final TextField host = new TextField(System.getenv().getOrDefault("SERVER_HOST", "localhost"));
    private final TextField port = new TextField(System.getenv().getOrDefault("SERVER_PORT", "3000"));
    private final Button connect = new Button("Connect");
    private Stage incidentWindow;
    private final java.util.Set<Alert> notifications = new java.util.HashSet<>();
    private final Label status = new Label("Enter the server host and port.");
    private FoodRescueClient client;
    private volatile boolean stopped;
    private Stage stage;
    private Scene connectionScene;
    private LoginResponse currentSession;

    @Override
    public void start(Stage stage) {
        this.stage = stage;
        Label title = new Label("Connect to FoodRescue");
        title.setStyle("-fx-font-size: 24; -fx-font-weight: bold;");
        host.setPromptText("Server host");
        host.setId("serverHost");
        port.setId("serverPort");
        connect.setId("connect");
        port.setPromptText("Server port");
        connect.setDefaultButton(true);
        connect.setMaxWidth(Double.MAX_VALUE);
        connect.setStyle("-fx-background-color: #23764b; -fx-text-fill: white; -fx-padding: 10;");
        connect.setOnAction(event -> connectOrDisconnect());
        status.setWrapText(true);
        VBox form = new VBox(12, title, new Label("Server host"), host,
                new Label("Port"), port, connect, status);
        form.setPadding(new Insets(28));
        form.setStyle("-fx-font-family: 'Segoe UI'; -fx-font-size: 14; -fx-background-color: #f6f8f6;");
        stage.setTitle("FoodRescue — Server connection");
        connectionScene = new Scene(form, 400, 360);
        stage.setScene(connectionScene);
        stage.setResizable(false);
        stage.show();
    }

    public void openIncidents() {
        if (currentSession == null || client == null || !client.isConnected()
                || currentSession.getRole() == com.foodrescue.common.enums.UserRole.RESTAURANT) return;
        if (incidentWindow != null) {
            incidentWindow.toFront();
            return;
        }
        try {
            var loader = new FXMLLoader(ClientApp.class.getResource("/incident-view.fxml"));
            var window = new Stage();
            window.initOwner(stage);
            window.setTitle("FoodRescue — Incident management");
            double height = Math.min(780, javafx.stage.Screen.getPrimary().getVisualBounds().getHeight() - 55);
            window.setScene(new Scene(loader.load(), 1040, height));
            window.setMinWidth(860);
            window.setMinHeight(550);
            IncidentView view = loader.getController();
            view.setClient(client, currentSession);
            window.setOnHidden(event -> {
                view.dispose();
                incidentWindow = null;
            });
            incidentWindow = window;
            window.show();
        } catch (IOException failure) {
            Alert alert = new Alert(Alert.AlertType.ERROR, "Could not open incident management.");
            alert.initOwner(stage);
            alert.showAndWait();
            System.getLogger(ClientApp.class.getName()).log(System.Logger.Level.ERROR, "Incident view", failure);
        }
    }

    public void showDonations() {
        LoginResponse session = currentSession;
        if (session == null) {
            showLoginView();
            return;
        }
        if (client == null || !client.isConnected()) return;

        var api = new DonationClient(client, session.getSessionId());
        try {
            Parent content = switch (session.getRole()) {
                case RESTAURANT -> DonationViews.restaurant(api, session.getUserId());
                case ORGANIZATION -> DonationViews.organization(api, session.getUserId());
                default -> throw new IllegalStateException("No donation screen for this account.");
            };
            Button back = new Button("Back to dashboard");
            back.setOnAction(event -> showAuthenticatedView());
            BorderPane root = new BorderPane(content);
            root.setTop(back);
            BorderPane.setMargin(back, new Insets(8, 16, 8, 16));
            stage.setTitle("FoodRescue — Donations");
            stage.setScene(new Scene(root, 1040, 720));
            stage.centerOnScreen();
        } catch (IOException failure) {
            System.getLogger(ClientApp.class.getName()).log(System.Logger.Level.ERROR, "FXML load failed", failure);
            Alert alert = new Alert(Alert.AlertType.ERROR, "Could not load the donation screen.");
            alert.initOwner(stage);
            alert.showAndWait();
        }
    }

    private void connectOrDisconnect() {
        if (client != null) {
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
        candidate.addNotificationListener(message -> Platform.runLater(() -> {
            if (client != candidate || currentSession == null
                    || !currentSession.getUserId().equals(message.getRecipientId())) return;
            Alert alert = new Alert(Alert.AlertType.INFORMATION, message.getText());
            alert.initOwner(stage);
            alert.initModality(javafx.stage.Modality.NONE);
            notifications.add(alert);
            alert.setOnHidden(event -> notifications.remove(alert));
            alert.setHeaderText(message.getType().name().replace('_', ' '));
            alert.show();
        }));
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
                        status.setText("Connected to " + serverHost + ":" + serverPort);

                        showLoginView();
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
                if (incidentWindow != null) incidentWindow.close();
                client = null;
                host.setDisable(false);
                port.setDisable(false);
                connect.setText("Connect");
                connect.setDisable(false);
                status.setText(message);
                stage.setTitle("FoodRescue — Server connection");
                stage.setScene(connectionScene);
                clearSession();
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

    public void showLoginView() {
        try {
            FXMLLoader loader = new FXMLLoader(
                    ClientApp.class.getResource("/login-view.fxml")
            );

            Parent root = loader.load();

            LoginView controller = loader.getController();
            controller.setApp(this);

            stage.setTitle("FoodRescue — Login");
            stage.setScene(new Scene(root, 400, 400));

        } catch (IOException failure) {
            status.setText("Could not load the login screen.");
        }
    }

    public void showRegistrationView() {
        try {
            FXMLLoader loader = new FXMLLoader(
                    ClientApp.class.getResource("/registration-view.fxml")
            );

            Parent root = loader.load();

            RegistrationView controller = loader.getController();
            controller.setApp(this);

            stage.setTitle("FoodRescue — Registration");
            stage.setScene(new Scene(root, 450, 700));

        } catch (IOException failure) {
            status.setText("Could not load the registration screen.");
        }
    }

    public void showAdminView() {
        try {
            FXMLLoader loader = new FXMLLoader(
                    ClientApp.class.getResource("/admin-view.fxml")
            );

            Parent root = loader.load();

            AdminView controller = loader.getController();
            controller.setApp(this);

            stage.setTitle("FoodRescue — Administrator Dashboard");
            stage.setScene(new Scene(root, 900, 550));
            controller.handleRefresh();

        } catch (IOException failure) {
            status.setText("Could not load the administrator dashboard.");
        }
    }
    public void showDashboardView() {
        try {
            FXMLLoader loader = new FXMLLoader(
                    ClientApp.class.getResource("/dashboard-view.fxml")
            );

            Parent root = loader.load();

            DashboardView controller = loader.getController();
            controller.setApp(this);

            stage.setTitle("FoodRescue — Dashboard");
            stage.setScene(new Scene(root, 800, 500));
            controller.populateDashboard();

        } catch (IOException failure) {
            status.setText("Could not load the dashboard.");
        }
    }

    /** DEV-05: the restaurant's menu screen, opened from the restaurant dashboard. */
    public void showMenuView() {
        try {
            FXMLLoader loader = new FXMLLoader(
                    ClientApp.class.getResource("/menu-view.fxml")
            );

            Parent root = loader.load();

            MenuView controller = loader.getController();

            stage.setTitle("FoodRescue — My menu");
            stage.setScene(new Scene(root, 760, 620));
            controller.setApp(this);

        } catch (IOException failure) {
            status.setText("Could not load the menu screen.");
        }
    }

    public void showAuthenticatedView() {
        if (currentSession == null) {
            showLoginView();
            return;
        }

        switch (currentSession.getRole()) {
            case ADMIN -> showAdminView();

            case RESTAURANT, ORGANIZATION, VOLUNTEER ->
                    showDashboardView();
        }
    }

    public FoodRescueClient getClient() {
        return client;
    }

    public LoginResponse getCurrentSession() {
        return currentSession;
    }

    public void setCurrentSession(LoginResponse session) {
        if (incidentWindow != null) incidentWindow.close();
        java.util.List.copyOf(notifications).forEach(Alert::close);
        this.currentSession = session;
    }

    public void clearSession() {
        setCurrentSession(null);
    }

    public void logout() {
        if (currentSession == null) {
            showLoginView();
            return;
        }

        AuthenticatedPayload payload = new AuthenticatedPayload(
                currentSession.getSessionId(),
                null
        );

        Request request = new Request(
                RequestType.LOGOUT,
                payload
        );

        Scene activeScene = stage.getScene();
        activeScene.getRoot().setDisable(true);

        getClient().send(request)
                .whenComplete((response, failure) ->
                        Platform.runLater(() -> {
                            activeScene.getRoot().setDisable(false);

                            if (currentSession == null
                                    || stage.getScene() != activeScene) {
                                return;
                            }

                            if (failure != null) {
                                showLogoutError(
                                        "Could not communicate with the server."
                                );
                                return;
                            }

                            if (!response.isSuccess()) {
                                showLogoutError(response.getError());
                                return;
                            }

                            clearSession();
                            showLoginView();
                        })
                );
    }

    private void showLogoutError(String message) {
        Alert alert = new Alert(Alert.AlertType.ERROR);

        alert.initOwner(stage);
        alert.setTitle("Logout Failed");
        alert.setHeaderText("Could not complete logout.");
        alert.setContentText(message);

        alert.showAndWait();
    }

    public static void main(String[] args) {
        launch(args);
    }
}
