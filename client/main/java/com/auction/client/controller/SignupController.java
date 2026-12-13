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
import javafx.scene.control.ToggleButton;

import java.io.IOException;

public class SignupController {

    @FXML private TextField      usernameField;
    @FXML private TextField      emailField;
    @FXML private PasswordField  passwordField;
    @FXML private PasswordField  confirmPasswordField;
    @FXML private ToggleButton   bidderToggle;
    @FXML private ToggleButton   sellerToggle;
    @FXML private Label          errorLabel;
    @FXML private Button         signupButton;

    private final Gson gson = new Gson();

    @FXML private void initialize() {
        hideError();
        bidderToggle.setSelected(true);
        applyToggleStyles();
        usernameField.textProperty().addListener((obs, o, n) -> hideError());
        emailField.textProperty().addListener((obs, o, n) -> hideError());
        passwordField.textProperty().addListener((obs, o, n) -> hideError());
        confirmPasswordField.textProperty().addListener((obs, o, n) -> hideError());
    }

    @FXML private void handleBidderToggle() {
        bidderToggle.setSelected(true);
        sellerToggle.setSelected(false);
        applyToggleStyles();
    }

    @FXML private void handleSellerToggle() {
        sellerToggle.setSelected(true);
        bidderToggle.setSelected(false);
        applyToggleStyles();
    }

    private void applyToggleStyles() {
        setActive(bidderToggle, bidderToggle.isSelected());
        setActive(sellerToggle, sellerToggle.isSelected());
    }

    private void setActive(ToggleButton btn, boolean active) {
        if (active) {
            if (!btn.getStyleClass().contains("role-toggle-active"))
                btn.getStyleClass().add("role-toggle-active");
        } else {
            btn.getStyleClass().remove("role-toggle-active");
        }
    }

    @FXML private void handleSignup() {
        String username = text(usernameField);
        String email    = text(emailField);
        String password = passwordField.getText()        == null ? "" : passwordField.getText();
        String confirm  = confirmPasswordField.getText() == null ? "" : confirmPasswordField.getText();
        String role     = sellerToggle.isSelected() ? "SELLER" : "BIDDER";

        if (username.isEmpty() || email.isEmpty() || password.isEmpty() || confirm.isEmpty()) {
            showError("Vui lòng nhập đầy đủ thông tin."); return;
        }
        if (!email.contains("@")) {
            showError("Email không hợp lệ."); return;
        }
        if (password.length() < 6) {
            showError("Mật khẩu phải có ít nhất 6 ký tự."); return;
        }
        if (!password.equals(confirm)) {
            showError("Mật khẩu xác nhận không khớp."); return;
        }

        signupButton.setDisable(true);
        AuctionWebSocketClient.getInstance().register(username, password, role, username, email)
                .thenAccept(res -> Platform.runLater(() -> {
                    signupButton.setDisable(false);
                    if (Boolean.TRUE.equals(res.ok) && res.payload != null) {
                        JsonObject data = res.payload.getAsJsonObject();
                        UserDTO user = gson.fromJson(data.get("user"), UserDTO.class);
                        UserSession.login(user.id, user.username, user.username, user.role);
                        try {
                            SceneNavigator.goHome(signupButton);
                        } catch (IOException e) {
                            showError("Lỗi chuyển màn hình: " + e.getMessage());
                        }
                    } else {
                        String msg = (res.error != null && res.error.message != null)
                                ? res.error.message
                                : "Đăng ký thất bại.";
                        showError(msg);
                    }
                }))
                .exceptionally(ex -> {
                    Platform.runLater(() -> {
                        signupButton.setDisable(false);
                        showError("Không thể kết nối tới máy chủ: " + ex.getCause().getMessage());
                    });
                    return null;
                });
    }

    @FXML private void handleLogin() throws IOException {
        SceneNavigator.switchRoot(signupButton,
                "/com/auction/client/fxml/Login.fxml", "Auction System — Đăng nhập");
    }

    private static String text(TextField f) {
        return f.getText() == null ? "" : f.getText().trim();
    }

    private void showError(String msg) {
        errorLabel.setText(msg);
        errorLabel.setVisible(true);
        errorLabel.setManaged(true);
    }

    private void hideError() {
        errorLabel.setVisible(false);
        errorLabel.setManaged(false);
    }
}
