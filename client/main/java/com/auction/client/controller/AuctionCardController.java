package com.auction.client.controller;

import com.auction.client.model.AuctionItem;
import com.auction.client.model.AuctionStatus;
import com.auction.client.service.AuctionService;
import com.auction.client.util.FxRequests;
import com.auction.client.util.SceneNavigator;
import javafx.css.PseudoClass;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.image.ImageView;

import java.io.IOException;

public class AuctionCardController {
    private static final PseudoClass URGENT = PseudoClass.getPseudoClass("urgent");

    @FXML private ImageView imageView;
    @FXML private Label imageCaption;
    @FXML private Label nameLabel;
    @FXML private Label statusLabel;
    @FXML private Label priceLabel;
    @FXML private Label bidCountLabel;
    @FXML private Label countdownLabel;
    @FXML private Button enterRoomButton;
    @FXML private Button payButton;

    private AuctionItem item;

    public void setItem(AuctionItem item) {
        this.item = item;
        nameLabel.setText(item.getName());
        imageCaption.setText(item.getCategory());
        refresh();
    }

    public void refresh() {
        if (item == null) {
            return;
        }
        statusLabel.setText(item.getStatus().getLabel());
        priceLabel.setText(item.formattedPrice());
        bidCountLabel.setText(item.formattedBidCount());
        countdownLabel.setText(item.formattedRemaining());
        countdownLabel.pseudoClassStateChanged(
                URGENT,
                (item.getStatus() == AuctionStatus.RUNNING && item.getRemainingSeconds() <= 3600)
                        || item.getStatus() == AuctionStatus.FINISHED);
        enterRoomButton.setDisable(false);
        boolean showPay = item.getStatus() == AuctionStatus.FINISHED && item.isCurrentUserLeader();
        payButton.setVisible(showPay);
        payButton.setManaged(showPay);
    }

    @FXML
    private void handlePay() {
        payButton.setDisable(true);
        FxRequests.display(AuctionService.pay(item.getId()), result -> {
            item.setStatus(AuctionStatus.PAID);
            payButton.setDisable(false);
            refresh();
            SceneNavigator.showInfo("Thanh toán", "Thanh toán thành công!");
        }, error -> {
            payButton.setDisable(false);
            SceneNavigator.showInfo("Thanh toán", error);
        });
    }

    @FXML
    private void handleOpenDetail() throws IOException {
        if (item == null || enterRoomButton.getScene() == null) {
            return;
        }
        AuctionDetailController detail = SceneNavigator.open(
                enterRoomButton,
                "/com/auction/client/fxml/AuctionDetail.fxml",
                "Auction System — " + item.getName());
        detail.show(item);
    }

}
