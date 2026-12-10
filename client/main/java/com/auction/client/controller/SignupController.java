package com.auction.client.controller;

import com.auction.client.util.FxRequests;
import com.auction.client.service.UserService;
import com.auction.client.util.SceneNavigator;
import com.auction.client.util.UserSession;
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
    private boolean signingIn;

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
        signingIn = true;
        FxRequests.display(UserService.register(username, password, email, role), user -> {
            signingIn = false;
            UserSession.login(user);
            try {
                SceneNavigator.goHome(signupButton);
            } catch (IOException e) {
                UserSession.logout();
                signupButton.setDisable(false);
                showError("Tài khoản đã tạo. Hãy quay lại đăng nhập.");
            }
        }, error -> {
            signingIn = false;
            signupButton.setDisable(false);
            showError(error);
        });
    }

    @FXML private void handleLogin() throws IOException {
        if (!signingIn) {
            SceneNavigator.switchRoot(signupButton,
                    "/com/auction/client/fxml/Login.fxml", "Auction System — Đăng nhập");
        }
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
