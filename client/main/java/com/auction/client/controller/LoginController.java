package com.auction.client.controller;

import com.auction.client.util.SceneNavigator;
import com.auction.client.util.UserSession;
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
        usernameField.textProperty().addListener((obs, oldVal, newVal) -> hideError());
        passwordField.textProperty().addListener((obs, oldVal, newVal) -> hideError());
    }
    @FXML
    private void handleLogin() throws IOException {
        String username = usernameField.getText() == null ? "" : usernameField.getText().trim();
        String password = passwordField.getText() == null ? "" : passwordField.getText();

        if (username.isEmpty() || password.isEmpty()) {
            showError("Vui lòng nhập đầy đủ tên đăng nhập và mật khẩu.");
            return;
        }
        hideError();
        UserSession.login(username, username, "BIDDER");
        SceneNavigator.goHome(loginButton);
    }
    @FXML
    private void handleRegister() throws IOException {
        SceneNavigator.switchRoot(loginButton, "/com/auction/client/fxml/Signup.fxml", "Auction System — Đăng ký");
    }
    @FXML private void handleForgotPassword() {
    }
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
