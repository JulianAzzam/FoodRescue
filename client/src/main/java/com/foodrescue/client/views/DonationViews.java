package com.foodrescue.client.views;

import com.foodrescue.client.DonationClient;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;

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
