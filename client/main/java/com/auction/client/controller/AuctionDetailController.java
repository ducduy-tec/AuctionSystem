package com.auction.client.controller;

import com.auction.client.model.AuctionItem;
import com.auction.client.model.AuctionStatus;
import com.auction.client.util.AuctionMapper;
import com.auction.client.service.ClientAuctionService;
import com.auction.client.util.SceneNavigator;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.shape.Rectangle;
import javafx.util.Duration;

import java.io.IOException;

public class AuctionDetailController {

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
    @FXML private Label   leaderNameLabel;
    @FXML private Label   leaderPriceLabel;
    @FXML private Button  enterRoomButton;
    @FXML private Button  payButton;

    private AuctionItem item;
    private Timeline countdown;

    @FXML
    private void initialize() {
        payButton.sceneProperty().addListener((obs, oldScene, newScene) -> {
            if (newScene == null) stopCountdown();
        });
    }

    public void show(AuctionItem item) {
        render(item);
        ClientAuctionService.display(ClientAuctionService.get(item.getId()), dto -> {
            if (itemNameLabel.getScene() != null && dto.item != null) render(AuctionMapper.toAuctionItem(dto));
        }, error -> SceneNavigator.showInfo("Phiên đấu giá", error));
    }

    private void render(AuctionItem item) {
        stopCountdown();
        this.item = item;
        itemNameTopLabel.setText(item.getName());
        placeholderRect.setFill(item.getPlaceholderColor());
        String initial = item.getName() != null && !item.getName().isBlank()
                ? String.valueOf(item.getName().trim().charAt(0)).toUpperCase()
                : "?";
        placeholderInitial.setText(initial);
        categoryLabel.setText(item.getCategory());
        startingPriceLabel.setText(item.formattedPrice());
        bidCountLabel.setText(item.getBidCount() + " lượt");
        itemNameLabel.setText(item.getName());
        currentPriceLabel.setText(item.formattedPrice());

        String leader = item.getLeaderName();
        boolean hasLeader = leader != null && !leader.isBlank();
        leaderNameLabel.setText(hasLeader ? leader : "Chưa có người trả giá");
        leaderPriceLabel.setText(hasLeader ? item.formattedPrice() : "");

        enterRoomButton.setDisable(false);
        refreshDynamicState();
        startCountdown();
    }

    private void refreshDynamicState() {
        if (item == null) return;
        AuctionStatus status = item.getStatus();
        statusBadge.setText(status.getLabel());
        applyStatusBadgeStyle(status.name());
        remainingLabel.setText(item.formattedRemaining());

        boolean showPay = status == AuctionStatus.FINISHED && item.isCurrentUserLeader();
        payButton.setVisible(showPay);
        payButton.setManaged(showPay);
    }

    private void startCountdown() {
        if (item == null) return;
        AuctionStatus status = item.getStatus();
        if (status != AuctionStatus.OPEN && status != AuctionStatus.RUNNING && status != AuctionStatus.FINISHED) {
            return;
        }
        countdown = new Timeline(new KeyFrame(Duration.seconds(1), e -> {
            if (item == null) {
                stopCountdown();
                return;
            }
            if (item.tick()) {
                ClientAuctionService.display(ClientAuctionService.get(item.getId()), dto -> {
                    if (itemNameLabel.getScene() != null && dto.item != null) render(AuctionMapper.toAuctionItem(dto));
                }, error -> SceneNavigator.showInfo("Phiên đấu giá", error));
            }
            refreshDynamicState();
            if (item.getStatus() == AuctionStatus.PAID || item.getStatus() == AuctionStatus.CANCELLED) {
                stopCountdown();
            }
        }));
        countdown.setCycleCount(Timeline.INDEFINITE);
        countdown.play();
    }

    private void stopCountdown() {
        if (countdown != null) {
            countdown.stop();
            countdown = null;
        }
    }

    @FXML
    private void handlePay() {
        payButton.setDisable(true);
        ClientAuctionService.display(ClientAuctionService.pay(item.getId()), result -> {
            item.setStatus(AuctionStatus.PAID);
            payButton.setDisable(false);
            refreshDynamicState();
            SceneNavigator.showInfo("Thanh toán", "Thanh toán thành công!");
        }, error -> {
            payButton.setDisable(false);
            SceneNavigator.showInfo("Thanh toán", error);
        });
    }

    @FXML
    private void handleBack() throws IOException {
        stopCountdown();
        SceneNavigator.goHome(itemNameLabel);
    }

    @FXML
    private void handleEnterRoom() throws IOException {
        if (item == null) return;
        stopCountdown();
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
            case "PAID"     -> "-fx-background-color:#1a3324; -fx-text-fill:#4fb572;";
            default         -> "-fx-background-color:#2a1a1a; -fx-text-fill:#e07a7a;";
        };
        statusBadge.setStyle(style +
                "-fx-background-radius:999; -fx-font-size:11px;" +
                "-fx-font-weight:bold; -fx-padding:4 12;");
    }
}
