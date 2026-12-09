package com.auction.client;

import com.auction.client.websocket.AuctionWebSocketClient;
import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Stage;

import java.io.IOException;
import java.util.Objects;

public class MainApp extends Application {

    @Override
    public void start(Stage stage) throws IOException {
        FXMLLoader loader = new FXMLLoader(
                Objects.requireNonNull(getClass().getResource("/com/auction/client/fxml/Login.fxml")));
        Parent root = loader.load();

        Scene scene = new Scene(root, 960, 640);
        stage.setTitle("Auction System — Đăng nhập");
        stage.setScene(scene);
        stage.setMinWidth(720);
        stage.setMinHeight(480);
        stage.show();
    }

    public static void main(String[] args) {
        launch(args);
    }

    @Override
    public void stop() {
        AuctionWebSocketClient.shared().disconnect();
    }
}
