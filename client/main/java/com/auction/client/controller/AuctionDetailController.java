package com.auction.client.controller;

import com.auction.client.model.AuctionItem;
import com.auction.client.util.SceneNavigator;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Rectangle;

import java.io.IOException;
import java.text.NumberFormat;
import java.util.Locale;

public class AuctionDetailController {

    private static final NumberFormat VND = NumberFormat.getInstance(Locale.of("vi", "VN"));
    @FXML private Label  itemNameTopLabel;
    @FXML private Label  statusBadge;
    @FXML private Rectangle placeholderRect;
    @FXML private Label     placeholderInitial;
    @FXML private Label     categoryLabel;
    @FXML private Label     startingPriceLabel;
    @FXML private Label     bidCountLabel;
    @FXML private Label     remainingLabel;
    @FXML private Label   itemNameLabel;
    @FXML private Label   currentPriceLabel;
    @FXML private Circle  leaderAvatar;
    @FXML private Label   leaderInitial;
    @FXML private Label   leaderNameLabel;
    @FXML private Label   leaderPriceLabel;
    @FXML private Button  enterRoomButton;
    @FXML private Label   statBidCount;
    @FXML private Label   statStatus;
    @FXML private Label   statTime;

    private AuctionItem item;
    public void show(AuctionItem item) {
        this.item = item;
        itemNameTopLabel.setText(item.getName());
        statusBadge.setText(item.getStatus().getLabel());
        applyStatusBadgeStyle(item.getStatus().name());
        placeholderRect.setFill(item.getPlaceholderColor());
        String initial = item.getName() != null && !item.getName().isBlank()
                ? String.valueOf(item.getName().trim().charAt(0)).toUpperCase()
                : "?";
        placeholderInitial.setText(initial);
        categoryLabel.setText(item.getCategory());
        startingPriceLabel.setText(item.formattedPrice());
        bidCountLabel.setText(item.getBidCount() + " lượt");
        remainingLabel.setText(item.formattedRemaining());
        itemNameLabel.setText(item.getName());
        currentPriceLabel.setText(item.formattedPrice());

        String leader = item.getLeaderName();
        boolean hasLeader = leader != null && !leader.isBlank();
        String leaderDisplay = hasLeader ? leader : "Chưa có người trả giá";
        leaderNameLabel.setText(leaderDisplay);
        leaderPriceLabel.setText(hasLeader ? item.formattedPrice() : "");
        String leaderInitialText = hasLeader
                ? String.valueOf(leader.trim().charAt(0)).toUpperCase()
                : "—";
        leaderInitial.setText(leaderInitialText);

        statBidCount.setText(String.valueOf(item.getBidCount()));
        statStatus.setText(item.getStatus().getLabel());
        statTime.setText(item.formattedRemaining());

        enterRoomButton.setDisable(false);
    }

    @FXML
    private void handleBack() throws IOException {
        SceneNavigator.goHome(itemNameLabel);
    }

    @FXML
    private void handleEnterRoom() throws IOException {
        if (item == null) return;
        AuctionRoomController room = SceneNavigator.open(
                enterRoomButton,
                "/com/auction/client/fxml/AuctionRoom.fxml",
                "Auction System — " + item.getName());
        room.open(item);
    }

    private void applyStatusBadgeStyle(String role) {
        String style = switch (role) {
            case "RUNNING"  -> "-fx-background-color:#1a2a1a; -fx-text-fill:#4fb572;";
            case "OPEN"     -> "-fx-background-color:#1a2233; -fx-text-fill:#5ab4f5;";
            case "FINISHED" -> "-fx-background-color:#2a2218; -fx-text-fill:#e0a35a;";
            default         -> "-fx-background-color:#2a1a1a; -fx-text-fill:#e07a7a;";
        };
        statusBadge.setStyle(style +
                "-fx-background-radius:999; -fx-font-size:11px;" +
                "-fx-font-weight:bold; -fx-padding:4 12;");
    }
}
