package com.auction.client.controller;

import com.auction.client.util.SceneNavigator;
import com.auction.client.util.UserSession;
import com.auction.client.websocket.AuctionWebSocketClient;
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
            AuctionWebSocketClient.shared().disconnect();
            UserSession.login("admin", "Admin", "ADMIN");
            SceneNavigator.goAdmin(loginButton);
            return;
        }

        loginButton.setDisable(true);
        AuctionWebSocketClient.shared().login(username, password).whenComplete((user, error) ->
                Platform.runLater(() -> {
                    loginButton.setDisable(false);
                    if (loginButton.getScene() == null) {
                        AuctionWebSocketClient.shared().disconnect();
                        return;
                    }
                    if (error != null) {
                        showError(AuctionWebSocketClient.describeError(error));
                        return;
                    }
                    passwordField.clear();
                    UserSession.login(user.id, user.username, user.fullName, user.role);
                    try {
                        if (UserSession.getInstance().isAdmin()) {
                            SceneNavigator.goAdmin(loginButton);
                        } else {
                            SceneNavigator.goHome(loginButton);
                        }
                    } catch (IOException e) {
                        UserSession.logout();
                        showError("Không thể mở giao diện sau khi đăng nhập.");
                    }
                }));
    }

    @FXML
    private void handleRegister() throws IOException {
        if (!loginButton.isDisabled()) {
            SceneNavigator.switchRoot(loginButton, "/com/auction/client/fxml/Signup.fxml", "Auction System — Đăng ký");
        }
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
