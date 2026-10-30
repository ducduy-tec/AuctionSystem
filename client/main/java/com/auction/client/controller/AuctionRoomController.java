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

    @FXML
    private void initialize() {
        roomNameLabel.setText("Phòng: Demo");
        statusLabel.setText("ĐANG DIỄN RA");
        priceSeries.setName("Giá cao nhất");
        priceChart.setAnimated(false);
        priceChart.getData().add(priceSeries);

        endTime = LocalDateTime.now().plusMinutes(5);
        startClock();
        startDemoBids(); //Demo trước
    }

    public void onNewBid(String bidderName, long amount, LocalDateTime time) {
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
                clockLabel.setText("00:00:00");
                statusLabel.setText("ĐÃ KẾT THÚC");
                setBidControlsDisabled(true);
                clockTimeline.stop();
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
        messageLabel.setText("");
    }

    @FXML
    private void onPlaceBid() {
        String digits = bidField.getText().replaceAll("[^0-9]", "");
        if (digits.isEmpty()) {
            messageLabel.setText("Vui lòng nhập giá hợp lệ.");
            return;
        }
        long amount = Long.parseLong(digits);
        if (amount <= currentPrice) {
            messageLabel.setText("Giá phải cao hơn giá hiện tại (" + MONEY.format(currentPrice) + " ₫).");
            return;
        }
        messageLabel.setText("");
        onNewBid("Tôi", amount, LocalDateTime.now());
        bidField.clear();
    }


    @FXML
    private void onExit() throws IOException {
        if (clockTimeline != null) {
            clockTimeline.stop();
        }
        SceneNavigator.goHome(exitButton);
    }

    //Demo
    private void startDemoBids() {
        Random random = new Random();
        String[] names = {"A", "B", "C", "D"};
        Timeline demo = new Timeline(new KeyFrame(Duration.seconds(2), e ->
                onNewBid(names[random.nextInt(names.length)],
                        currentPrice + 10_000L * (1 + random.nextInt(5)), LocalDateTime.now())));
        demo.setCycleCount(Timeline.INDEFINITE);
        demo.play();
    }
}