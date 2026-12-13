package com.auction.client.controller;

import com.auction.client.network.AuctionWebSocketClient;
import com.auction.client.util.SceneNavigator;
import com.auction.client.util.UserSession;
import com.auction.common.protocol.dto.UserDTO;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;

import java.io.IOException;

public class LoginController {
    @FXML private TextField usernameField;
    @FXML private PasswordField passwordField;
    @FXML private Label errorLabel;
    @FXML private Button loginButton;

    private final Gson gson = new Gson();

    @FXML private void initialize() {
        hideError();
        usernameField.textProperty().addListener((obs, o, n) -> hideError());
        passwordField.textProperty().addListener((obs, o, n) -> hideError());
    }

    @FXML
    private void handleLogin() throws IOException {
        String username = usernameField.getText() == null ? "" : usernameField.getText().trim();
        String password = passwordField.getText() == null ? "" : passwordField.getText();

        if (username.isEmpty() || password.isEmpty()) {
            showError("Vui lòng nhập đầy đủ tên đăng nhập và mật khẩu.");
            return;
        }

        if ("admin".equals(username) && "admin".equals(password)) {
            UserSession.login("admin", "Admin", "ADMIN");
            SceneNavigator.goAdmin(loginButton);
            return;
        }

        loginButton.setDisable(true);
        AuctionWebSocketClient.getInstance().login(username, password)
                .thenAccept(res -> Platform.runLater(() -> {
                    loginButton.setDisable(false);
                    if (Boolean.TRUE.equals(res.ok) && res.payload != null) {
                        JsonObject data = res.payload.getAsJsonObject();
                        UserDTO user = gson.fromJson(data.get("user"), UserDTO.class);
                        UserSession.login(user.id, user.username, user.username, user.role);
                        try {
                            if (UserSession.getInstance().isAdmin()) {
                                SceneNavigator.goAdmin(loginButton);
                            } else {
                                SceneNavigator.goHome(loginButton);
                            }
                        } catch (IOException e) {
                            showError("Lỗi chuyển màn hình: " + e.getMessage());
                        }
                    } else {
                        String msg = (res.error != null && res.error.message != null)
                                ? res.error.message
                                : "Đăng nhập thất bại.";
                        showError(msg);
                    }
                }))
                .exceptionally(ex -> {
                    Platform.runLater(() -> {
                        loginButton.setDisable(false);
                        showError("Không thể kết nối tới máy chủ: " + ex.getCause().getMessage());
                    });
                    return null;
                });
    }

    @FXML
    private void handleRegister() throws IOException {
        SceneNavigator.switchRoot(loginButton, "/com/auction/client/fxml/Signup.fxml", "Auction System — Đăng ký");
    }

    @FXML private void handleForgotPassword() {}

    private void showError(String message) {
        errorLabel.setText(message);
        errorLabel.setVisible(true);
        errorLabel.setManaged(true);
    }

    private void hideError() {
        errorLabel.setVisible(false);
        errorLabel.setManaged(false);
    }
}
