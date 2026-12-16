package com.foodrescue.client.views;

import com.foodrescue.client.DonationClient;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.stage.Stage;

import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.UUID;

public final class DonationViews {
    private DonationViews() { }

    static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm")
            .withResolverStyle(ResolverStyle.STRICT);

    public static Stage createWindow(Stage owner, DonationClient client, UUID accountId, boolean restaurant)
            throws IOException {
        Parent view = restaurant ? restaurant(client, accountId) : organization(client, accountId);
        Stage window = new Stage();
        window.initOwner(owner);
        window.setTitle(restaurant ? "FoodRescue • Restaurant" : "FoodRescue • Organization");
        window.setScene(new Scene(view, 1040, 720));
        window.setMinWidth(900);
        window.setMinHeight(550);
        return window;
    }

    public static Parent restaurant(DonationClient client, UUID id) throws IOException {
        var loader = new FXMLLoader(DonationViews.class.getResource("/restaurant-donation-view.fxml"));
        Parent view = loader.load();
        loader.<RestaurantDonationView>getController().open(client, id);
        return view;
    }

    public static Parent organization(DonationClient client, UUID id) throws IOException {
        var loader = new FXMLLoader(DonationViews.class.getResource("/organization-donation-view.fxml"));
        Parent view = loader.load();
        loader.<OrganizationDonationView>getController().open(client, id);
        return view;
    }

    static LocalDateTime time(TextField field, String name, boolean optional) {
        String value = field.getText().strip();
        if (value.isEmpty() && optional) return null;
        try {
            return LocalDateTime.parse(value, TIME);
        } catch (DateTimeParseException ex) {
            throw new IllegalArgumentException(name + " must use YYYY-MM-DD HH:mm.");
        }
    }

    static void message(Label label, String text, boolean error) {
        label.setText(text);
        label.setStyle(error ? "-fx-text-fill: #a43724;" : "-fx-text-fill: #17654f;");
    }
}
