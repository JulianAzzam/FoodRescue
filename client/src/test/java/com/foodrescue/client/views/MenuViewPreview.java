package com.foodrescue.client.views;

import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.stage.Stage;

/**
 * Opens ONLY the menu screen, for trying it out during development.
 * Lives in src/test so it is never part of the real client.
 * Run: right-click this file -> Run 'MenuViewPreview.main()'.
 */
public class MenuViewPreview {

    public static void main(String[] args) {
        Application.launch(App.class, args);
    }

    public static class App extends Application {
        @Override
        public void start(Stage stage) throws Exception {
            FXMLLoader loader = new FXMLLoader(MenuViewPreview.class.getResource("/menu-view.fxml"));
            stage.setScene(new Scene(loader.load()));
            stage.setTitle("FoodRescue - Menu (preview)");
            stage.show();
        }
    }
}
