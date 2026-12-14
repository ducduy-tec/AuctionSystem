package com.auction.client.controller;

import com.auction.client.model.AuctionItem;
import com.auction.client.model.AuctionStatus;
import com.auction.client.network.AuctionWebSocketClient;
import com.auction.client.util.SceneNavigator;
import javafx.application.Platform;
import javafx.scene.control.Button;

final class PaymentAction {
    private PaymentAction() {}

    static void submit(Button button, AuctionItem item, Runnable refresh) {
        if (item == null || button.isDisabled()) return;
        button.setDisable(true);
        try {
            AuctionWebSocketClient.getInstance().payAuction(item.getId()).whenComplete((reply, error) ->
                    Platform.runLater(() -> {
                        button.setDisable(false);
                        if (error != null || !Boolean.TRUE.equals(reply.ok)) {
                            String message = error != null ? error.getMessage() : reply.error.message;
                            SceneNavigator.showInfo("Thanh toán", message);
                            return;
                        }
                        item.setStatus(AuctionStatus.PAID);
                        if (button.getScene() != null) {
                            refresh.run();
                            SceneNavigator.showInfo("Thanh toán", "Thanh toán thành công!");
                        }
                    }));
        } catch (RuntimeException e) {
            button.setDisable(false);
            SceneNavigator.showInfo("Thanh toán", e.getMessage());
        }
    }
}
