package com.auction.client.util;

import javafx.fxml.FXMLLoader;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.stage.Stage;

import java.io.IOException;
import java.util.Objects;

public final class SceneNavigator {
    private SceneNavigator() {
    }

    public static void switchRoot(Node any, String fxmlPath, String title) throws IOException {
        open(any, fxmlPath, title);
    }

    public static <T> T open(Node any, String fxmlPath, String title) throws IOException {
        Stage stage = (Stage) any.getScene().getWindow();
        FXMLLoader loader = new FXMLLoader(Objects.requireNonNull(SceneNavigator.class.getResource(fxmlPath)));
        Parent root = loader.load();
        stage.getScene().setRoot(root);
        stage.setTitle(title);
        return loader.getController();
    }

    public static void goMyProducts(Node any) throws IOException {
        switchRoot(any, "/com/auction/client/fxml/MyProducts.fxml", "Auction System — Sản phẩm của tôi");
    }

    public static void goAdmin(Node any) throws IOException {
        switchRoot(any, "/com/auction/client/fxml/AdminView.fxml", "Auction System — Admin Panel");
    }

    public static void goHome(Node any) throws IOException {
        Stage stage = (Stage) any.getScene().getWindow();
        Parent root = FXMLLoader.load(Objects.requireNonNull(
                SceneNavigator.class.getResource("/com/auction/client/fxml/Home.fxml")));
        stage.getScene().setRoot(root);
        stage.setTitle("Auction System — Trang chủ");
        stage.setMinWidth(1100);
        stage.setMinHeight(720);
        if (stage.getWidth() < 1280) {
            stage.setWidth(1280);
        }
        if (stage.getHeight() < 800) {
            stage.setHeight(800);
        }
        stage.centerOnScreen();
    }

    public static void showInfo(String title, String message) {
        javafx.scene.control.Alert alert = new javafx.scene.control.Alert(javafx.scene.control.Alert.AlertType.INFORMATION);
        alert.setTitle(title);
        alert.setHeaderText(null);
        alert.setContentText(message);
        alert.showAndWait();
    }
}
