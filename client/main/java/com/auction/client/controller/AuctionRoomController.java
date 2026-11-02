package com.auction.client.controller;

import java.io.IOException;
import java.text.NumberFormat;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Random;

import com.auction.client.util.SceneNavigator;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.scene.chart.LineChart;
import javafx.scene.chart.XYChart;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.TextField;
import javafx.stage.Stage;
import javafx.util.Duration;

public class AuctionRoomController {

    private static final int MAX_CHART_POINTS = 30;
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final NumberFormat MONEY = NumberFormat.getInstance(Locale.of("vi", "VN"));

    @FXML private Label roomNameLabel;
    @FXML private Label statusLabel;
    @FXML private Label clockLabel;
    @FXML private Button exitButton;
    @FXML private LineChart<String, Number> priceChart;
    @FXML private Label leaderNameLabel;
    @FXML private Label leaderPriceLabel;
    @FXML private ListView<String> historyListView;
    @FXML private Label messageLabel;
    @FXML private TextField bidField;
    @FXML private Button plus10kButton;
    @FXML private Button plus50kButton;
    @FXML private Button plus100kButton;
    @FXML private Button placeBidButton;

    private final XYChart.Series<String, Number> priceSeries = new XYChart.Series<>();
    private LocalDateTime endTime;
    private long currentPrice = 1_000;
    private Timeline clockTimeline;
    private Timeline demoTimeline;

    @FXML
    private void initialize() {
        roomNameLabel.setText("Phòng: Demo");
        statusLabel.setText("ĐANG DIỄN RA");
        priceSeries.setName("Giá cao nhất");
        priceChart.setAnimated(false);
        priceChart.getData().add(priceSeries);

        endTime = LocalDateTime.now().plusMinutes(2);
        hideMessage();
        bidField.textProperty().addListener((obs, oldVal, newVal) -> hideMessage());
        startClock();
        startDemoBids(); //Demo trước
    }

    public void onNewBid(String bidderName, long amount, LocalDateTime time) {
        if (isEnded()) {
            return;
        }
        Platform.runLater(() -> {
            currentPrice = amount;
            leaderNameLabel.setText(bidderName);
            leaderPriceLabel.setText(MONEY.format(amount) + " ₫");

            String t = time.format(TIME_FMT);
            historyListView.getItems().add(0, t + "  " + bidderName + "  " + MONEY.format(amount) + " ₫");

            priceSeries.getData().add(new XYChart.Data<>(t, amount));
            if (priceSeries.getData().size() > MAX_CHART_POINTS) {
                priceSeries.getData().remove(0);
            }
        });
    }

    private void startClock() {
        clockTimeline = new Timeline(new KeyFrame(Duration.seconds(1), e -> {
            java.time.Duration left = java.time.Duration.between(LocalDateTime.now(), endTime);
            if (left.isNegative() || left.isZero()) {
                endAuction();
            } else {
                clockLabel.setText(String.format("%02d:%02d:%02d",
                        left.toHours(), left.toMinutesPart(), left.toSecondsPart()));
            }
        }));
        clockTimeline.setCycleCount(Timeline.INDEFINITE);
        clockTimeline.play();
    }

    private void setBidControlsDisabled(boolean disabled) {
        bidField.setDisable(disabled);
        plus10kButton.setDisable(disabled);
        plus50kButton.setDisable(disabled);
        plus100kButton.setDisable(disabled);
        placeBidButton.setDisable(disabled);
    }
    @FXML private void onAdd10k() { fillBid(10_000); }

    @FXML private void onAdd50k() { fillBid(50_000); }

    @FXML private void onAdd100k() { fillBid(100_000); }

    private void fillBid(long step) {
        bidField.setText(String.valueOf(currentPrice + step));
        hideMessage();
    }

    @FXML
    private void onPlaceBid() {
        if (isEnded()) {
            showMessage("Phiên đã kết thúc.");
            return;
        }
        String digits = bidField.getText().replaceAll("[^0-9]", "");
        if (digits.isEmpty()) {
            showMessage("Vui lòng nhập giá hợp lệ.");
            return;
        }
        long amount = Long.parseLong(digits);
        if (amount <= currentPrice) {
            showMessage("Giá phải cao hơn giá hiện tại (" + MONEY.format(currentPrice) + " ₫).");
            return;
        }
        hideMessage();
        onNewBid("Tôi", amount, LocalDateTime.now());
        bidField.clear();
    }


    private void showMessage(String text) {
        messageLabel.setText(text);
        messageLabel.setVisible(true);
        messageLabel.setManaged(true);
    }

    private void hideMessage() {
        messageLabel.setText("");
        messageLabel.setVisible(false);
        messageLabel.setManaged(false);
    }

    @FXML
    private void onExit() throws IOException {
        stopTimelines();
        SceneNavigator.goHome(exitButton);
    }

    private boolean isEnded() {
        return endTime != null && !LocalDateTime.now().isBefore(endTime);
    }

    private void endAuction() {
        clockLabel.setText("00:00:00");
        statusLabel.setText("ĐÃ KẾT THÚC");
        setBidControlsDisabled(true);
        stopTimelines();
    }

    private void stopTimelines() {
        if (clockTimeline != null) {
            clockTimeline.stop();
        }
        if (demoTimeline != null) {
            demoTimeline.stop();
        }
    }

    //Demo
    private void startDemoBids() {
        Random random = new Random();
        String[] names = {"A", "B", "C", "D"};
        demoTimeline = new Timeline(new KeyFrame(Duration.seconds(5), e -> {
            if (isEnded()) {
                demoTimeline.stop();
                return;
            }
            onNewBid(names[random.nextInt(names.length)],
                    currentPrice + 10_000L * (1 + random.nextInt(5)), LocalDateTime.now());
        }));
        demoTimeline.setCycleCount(Timeline.INDEFINITE);
        demoTimeline.play();
    }
}