package com.auction.client.controller;

import com.auction.common.util.PasswordUtil;
import com.auction.client.util.SceneNavigator;
import com.auction.client.util.UserSession;
import com.auction.client.websocket.AuctionWebSocketClient;
import com.auction.common.exception.DataAccessException;
import com.auction.common.model.user.Bidder;
import com.auction.common.model.user.Seller;
import com.auction.common.model.user.User;
import com.auction.server.dao.impl.UserDaoImpl;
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

        try {
            UserDaoImpl dao = new UserDaoImpl();
            if (dao.findByUsername(username) != null) {
                showError("Tên đăng nhập đã tồn tại.");
                return;
            }
            String hash = PasswordUtil.hash(password);
            User newUser = role.equals("SELLER")
                    ? new Seller(null, username, hash, username, email, "")
                    : new Bidder(null, username, hash, username, email, 0.0, "");
            dao.insert(newUser);
            signInAfterSignup(username, password);
        } catch (DataAccessException e) {
            showError("Lỗi: " + e.getMessage());
        }
    }

    private void signInAfterSignup(String username, String password) {
        signupButton.setDisable(true);
        signingIn = true;
        AuctionWebSocketClient.shared().login(username, password).whenComplete((user, error) ->
                Platform.runLater(() -> {
                    signingIn = false;
                    passwordField.clear();
                    confirmPasswordField.clear();
                    if (error != null) {
                        showError("Tài khoản đã được tạo. Hãy quay lại màn hình đăng nhập. "
                                + AuctionWebSocketClient.describeError(error));
                        return;
                    }
                    UserSession.login(user.id, user.username, user.fullName, user.role);
                    try {
                        SceneNavigator.goHome(signupButton);
                    } catch (IOException e) {
                        UserSession.logout();
                        showError("Tài khoản đã được tạo. Hãy quay lại màn hình đăng nhập.");
                    }
                }));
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
