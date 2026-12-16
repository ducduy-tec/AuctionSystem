package com.auction.client.controller;

import com.auction.common.model.AntiSnipingPolicy;

import com.auction.client.model.AuctionItem;
import com.auction.client.model.AuctionStatus;
import com.auction.client.network.AuctionWebSocketClient;
import com.auction.client.util.AuctionMapper;
import com.auction.client.util.SceneNavigator;
import com.auction.client.util.UserSession;
import com.auction.common.protocol.EventType;
import com.auction.common.protocol.dto.AuctionDTO;
import com.auction.common.protocol.dto.BidDTO;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.chart.LineChart;
import javafx.scene.chart.NumberAxis;
import javafx.scene.chart.XYChart;
import javafx.util.StringConverter;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.TextField;
import javafx.util.Duration;

import java.io.IOException;
import java.text.NumberFormat;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

public class AuctionRoomController {

    private static final int MAX_CHART_POINTS = 30;
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final NumberFormat MONEY = NumberFormat.getInstance(Locale.of("vi", "VN"));

    @FXML private Label roomNameLabel;
    @FXML private Label statusLabel;
    @FXML private Label clockLabel;
    @FXML private Button exitButton;
    @FXML private LineChart<Number, Number> priceChart;
    @FXML private NumberAxis timeAxis;
    @FXML private Label leaderNameLabel;
    @FXML private Label leaderPriceLabel;
    @FXML private ListView<String> historyListView;
    @FXML private Label messageLabel;
    @FXML private TextField bidField;
    @FXML private Button plus10kButton;
    @FXML private Button plus50kButton;
    @FXML private Button plus100kButton;
    @FXML private Button placeBidButton;
    @FXML private Button payButton;
    @FXML private TextField autoBidMaxField;
    @FXML private TextField autoBidIncrementField;
    @FXML private Button enableAutoBidButton;
    @FXML private Button disableAutoBidButton;

    private final XYChart.Series<Number, Number> priceSeries = new XYChart.Series<>();
    private long chartOriginMillis = -1;
    private final Gson gson = new Gson();

    private AuctionItem currentItem;
    private AuctionDTO currentAuctionDto;
    private AuctionStatus roomStatus = AuctionStatus.OPEN;
    private LocalDateTime targetTime;
    private boolean autoBidEnabled;
    private boolean savingAutoBid;
    private long currentPrice = 0;
    private Timeline clockTimeline;

    @FXML
    private void initialize() {
        roomNameLabel.setText("Phòng đấu giá");
        statusLabel.setText("ĐANG DIỄN RA");
        priceSeries.setName("Giá cao nhất");
        priceChart.setAnimated(false);
        priceChart.setCreateSymbols(true);
        timeAxis.setForceZeroInRange(false);
        timeAxis.setTickLabelFormatter(new StringConverter<>() {
            @Override
            public String toString(Number value) {
                return Long.toString(Math.round(value.doubleValue()));
            }

            @Override
            public Number fromString(String string) {
                return 0;
            }
        });
        priceChart.getData().add(priceSeries);

        hideMessage();
        bidField.textProperty().addListener((obs, oldVal, newVal) -> hideMessage());
        autoBidMaxField.textProperty().addListener((obs, oldVal, newVal) -> hideMessage());
        autoBidIncrementField.textProperty().addListener((obs, oldVal, newVal) -> hideMessage());
        clockLabel.sceneProperty().addListener((obs, oldScene, newScene) -> {
            if (newScene == null) {
                cleanupRoom();
            }
        });
    }

    public void open(AuctionItem item) {
        cleanupRoom();
        this.currentItem = item;
        roomNameLabel.setText(item.getName());

        historyListView.getItems().clear();
        clearChart();

        currentAuctionDto = null;
        autoBidEnabled = false;
        savingAutoBid = false;
        autoBidMaxField.clear();
        autoBidIncrementField.clear();
        applyFallbackItem(item);
        setBidControlsDisabled(true);
        connectAndLoadFromServer(item.getId());
    }

    private void applyFallbackItem(AuctionItem item) {
        currentPrice = Math.max(0L, (long) item.getCurrentHighestBid());
        roomStatus = item.getStatus();
        long seconds = Math.max(item.getRemainingSeconds(), 0);
        targetTime = LocalDateTime.now().plusSeconds(Math.max(seconds, 1));
        String leader = item.getLeaderName();
        leaderNameLabel.setText(leader != null && !leader.isBlank() ? leader : "Chưa có");
        statusLabel.setText(roomStatus.getLabel());
        leaderPriceLabel.setText(MONEY.format(currentPrice) + " ₫");
    }

    private void connectAndLoadFromServer(String auctionId) {
        AuctionWebSocketClient client = AuctionWebSocketClient.getInstance();
        client.setEventListener(this::handleServerEvent);

        AuctionItem item = currentItem;
        client.subscribe(auctionId)
                .thenCompose(res -> Boolean.TRUE.equals(res.ok) ? client.getAuction(auctionId)
                        : java.util.concurrent.CompletableFuture.completedFuture(res))
                .thenAccept(res -> Platform.runLater(() -> {
                    if (currentItem != item) return;
                    if (Boolean.TRUE.equals(res.ok) && res.payload != null) {
                        JsonObject data = res.payload.getAsJsonObject();
                        if (data.has("auction") && !data.get("auction").isJsonNull()) {
                            currentAuctionDto = gson.fromJson(data.get("auction"), AuctionDTO.class);
                            displayAutoBidSettings(data.getAsJsonObject("autoBid"));
                            AuctionItem mapped = AuctionMapper.fromDTO(currentAuctionDto);
                            currentPrice = currentAuctionDto.currentPrice;
                            roomStatus = mapped.getStatus();
                            targetTime = resolveTargetTimeFromDto(currentAuctionDto, roomStatus);

                            if (currentItem != null) {
                                currentItem.setStatus(roomStatus);
                                currentItem.setLeaderId(currentAuctionDto.leaderId);
                                if (currentAuctionDto.leaderName != null) {
                                    currentItem.setLeaderName(currentAuctionDto.leaderName);
                                }
                            }

                            String leader = currentAuctionDto.leaderName;
                            leaderNameLabel.setText(leader != null && !leader.isBlank() ? leader : "Chưa có");
                            statusLabel.setText(roomStatus.getLabel());
                            leaderPriceLabel.setText(MONEY.format(currentPrice) + " ₫");
                        }

                        historyListView.getItems().clear();
                        clearChart();
                        JsonArray bids = data.getAsJsonArray("recentBids");
                        if (bids != null) {
                            for (JsonElement el : bids) {
                                BidDTO b = gson.fromJson(el, BidDTO.class);
                                appendBidToView(b.bidderName, b.amount, b.timestamp);
                            }
                        }

                        stopTimelines();
                        applyRoomState();
                    } else if (res.error != null) {
                        showMessage(res.error.message);
                    }
                }))
                .exceptionally(ex -> {
                    Platform.runLater(() -> {
                        if (currentItem == item) showMessage("Không thể tải phiên từ server: " + ex.getMessage());
                    });
                    return null;
                });
    }

    private void handleServerEvent(EventType event, JsonObject data) {
        if (currentItem == null) return;
        String eventAuctionId = data.has("auctionId") && !data.get("auctionId").isJsonNull()
                ? data.get("auctionId").getAsString() : null;
        if (eventAuctionId != null && !eventAuctionId.equals(currentItem.getId())) {
            return;
        }

        if (event == EventType.BID_PLACED) {
            long newPrice = data.has("newPrice") ? data.get("newPrice").getAsLong() : currentPrice;
            String leaderId = data.has("leaderId") && !data.get("leaderId").isJsonNull()
                    ? data.get("leaderId").getAsString() : null;
            String leaderName = data.has("leaderName") && !data.get("leaderName").isJsonNull()
                    ? data.get("leaderName").getAsString() : "Người chơi";

            long bidMillis = System.currentTimeMillis();
            if (data.has("bid") && data.get("bid").isJsonObject()) {
                BidDTO bidDto = gson.fromJson(data.get("bid"), BidDTO.class);
                if (bidDto.timestamp > 0) {
                    bidMillis = bidDto.timestamp;
                }
            }

            if (data.has("endTime") && !data.get("endTime").isJsonNull()) {
                long newEndMillis = data.get("endTime").getAsLong();
                if (newEndMillis > 0 && currentAuctionDto != null && newEndMillis > currentAuctionDto.endTime) {
                    currentAuctionDto.endTime = newEndMillis;
                    targetTime = toLocalDateTime(newEndMillis);
                    // A confirmed bid can arrive just after the local clock reached the old deadline.
                    if (roomStatus == AuctionStatus.FINISHED && !isTargetReached()) {
                        roomStatus = AuctionStatus.RUNNING;
                        currentItem.setStatus(roomStatus);
                        statusLabel.setText(roomStatus.getLabel());
                        setBidControlsDisabled(UserSession.getInstance().isSeller());
                    }
                    updateClockText();
                    showMessage(AntiSnipingPolicy.message());
                }
            }

            currentPrice = newPrice;
            leaderNameLabel.setText(leaderName);
            leaderPriceLabel.setText(MONEY.format(newPrice) + " ₫");
            if (currentItem != null) {
                currentItem.setLeaderId(leaderId);
                currentItem.setLeaderName(leaderName);
            }
            if (currentAuctionDto != null) {
                currentAuctionDto.currentPrice = newPrice;
                currentAuctionDto.leaderId = leaderId;
                currentAuctionDto.leaderName = leaderName;
            }
            appendBidToView(leaderName, newPrice, bidMillis);
            updatePayButtonVisibility();
        } else if (event == EventType.AUCTION_ENDED) {
            endAuction();
        } else if (event == EventType.AUCTION_STATUS_CHANGED) {
            String statusStr = data.has("status") ? data.get("status").getAsString() : "";
            if ("PAID".equalsIgnoreCase(statusStr)) {
                displayPaid();
                return;
            }
            if ("CANCELED".equalsIgnoreCase(statusStr) || "CANCELLED".equalsIgnoreCase(statusStr)) {
                roomStatus = AuctionStatus.CANCELLED;
                clockLabel.setText("00:00:00");
                statusLabel.setText(AuctionStatus.CANCELLED.getLabel());
                setBidControlsDisabled(true);
                stopTimelines();
                showMessage("Phiên đấu giá đã bị hủy.");
            }
        }
    }

    private void applyRoomState() {
        boolean isSeller = UserSession.getInstance().isSeller();
        updatePayButtonVisibility();

        if (roomStatus == AuctionStatus.RUNNING) {
            startClock();
            if (isSeller) {
                setBidControlsDisabled(true);
                showMessage("Người bán (Seller) không thể đặt giá.");
            } else {
                setBidControlsDisabled(false);
                hideMessage();
            }
            return;
        }

        if (roomStatus == AuctionStatus.OPEN) {
            setBidControlsDisabled(true);
            showMessage(isSeller
                    ? "Người bán (Seller) không thể đặt giá."
                    : "Phiên chưa mở. Chưa thể đặt giá.");
            startClock();
            return;
        }

        if (roomStatus == AuctionStatus.FINISHED) {
            setBidControlsDisabled(true);
            startClock();
            showMessage(isRoomLeader()
                    ? "Phiên kết thúc! Hãy nhấn Thanh toán trong vòng 5 phút."
                    : "Phiên đã kết thúc. Đang chờ người dẫn đầu thanh toán.");
            return;
        }

        clockLabel.setText("00:00:00");
        setBidControlsDisabled(true);
        showMessage(roomStatus == AuctionStatus.PAID
                ? "Phiên đã thanh toán thành công."
                : (isSeller ? "Người bán (Seller) không thể đặt giá." : "Phiên không còn nhận giá."));
    }

    public void onNewBid(String bidderName, long amount, LocalDateTime time) {
        if (roomStatus != AuctionStatus.RUNNING || isTargetReached()) {
            return;
        }
        Platform.runLater(() -> {
            currentPrice = amount;
            leaderNameLabel.setText(bidderName);
            leaderPriceLabel.setText(MONEY.format(amount) + " ₫");
            long timestamp = time == null
                    ? System.currentTimeMillis()
                    : time.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
            appendBidToView(bidderName, amount, timestamp);
        });
    }

    private void clearChart() {
        priceSeries.getData().clear();
        chartOriginMillis = -1;
    }

    private void appendBidToView(String bidderName, long amount, long timestampMillis) {
        long timestamp = timestampMillis > 0 ? timestampMillis : System.currentTimeMillis();
        String displayName = (bidderName != null && !bidderName.isBlank()) ? bidderName : "Ẩn danh";
        String t = toLocalDateTime(timestamp).format(TIME_FMT);
        historyListView.getItems().add(0, t + "  " + displayName + "  " + MONEY.format(amount) + " ₫");

        if (chartOriginMillis < 0) {
            chartOriginMillis = timestamp;
        }
        double x = timestamp - chartOriginMillis;
        if (!priceSeries.getData().isEmpty()) {
            double lastX = priceSeries.getData().get(priceSeries.getData().size() - 1).getXValue().doubleValue();
            if (x <= lastX) {
                x = lastX + 1;
            }
        }
        XYChart.Data<Number, Number> point = new XYChart.Data<>(x, amount);
        point.nodeProperty().addListener((obs, previous, node) -> markHighestSymbol());
        priceSeries.getData().add(point);
        if (priceSeries.getData().size() > MAX_CHART_POINTS) {
            priceSeries.getData().remove(0);
        }
        markHighestSymbol();
    }

    private void markHighestSymbol() {
        var points = priceSeries.getData();
        int highestIndex = -1;
        double highest = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < points.size(); i++) {
            double price = points.get(i).getYValue().doubleValue();
            if (price >= highest) {
                highest = price;
                highestIndex = i;
            }
        }
        for (int i = 0; i < points.size(); i++) {
            Node node = points.get(i).getNode();
            if (node == null) {
                continue;
            }
            if (i == highestIndex) {
                if (!node.getStyleClass().contains("highest-price")) {
                    node.getStyleClass().add("highest-price");
                }
            } else {
                node.getStyleClass().remove("highest-price");
            }
        }
    }

    private void startClock() {
        updateClockText();
        clockTimeline = new Timeline(new KeyFrame(Duration.seconds(1), e -> updateClockText()));
        clockTimeline.setCycleCount(Timeline.INDEFINITE);
        clockTimeline.play();
    }

    private void updateClockText() {
        if (targetTime == null) {
            clockLabel.setText("00:00:00");
            return;
        }
        java.time.Duration left = java.time.Duration.between(LocalDateTime.now(), targetTime);
        if (left.isNegative() || left.isZero()) {
            if (roomStatus == AuctionStatus.OPEN) {
                transitionToRunning();
            } else if (roomStatus == AuctionStatus.RUNNING) {
                endAuction();
            } else if (roomStatus == AuctionStatus.FINISHED) {
                cancelForUnpaid();
            }
            return;
        }
        // A partially elapsed second still counts toward the remaining bidding time.
        if (left.getNano() != 0) left = left.plusSeconds(1);
        clockLabel.setText(String.format("%02d:%02d:%02d",
                left.toHours(), left.toMinutesPart(), left.toSecondsPart()));
    }

    private void transitionToRunning() {
        roomStatus = AuctionStatus.RUNNING;
        statusLabel.setText(AuctionStatus.RUNNING.getLabel());
        if (currentAuctionDto != null && currentAuctionDto.endTime > 0) {
            targetTime = toLocalDateTime(currentAuctionDto.endTime);
        }
        if (targetTime == null || !LocalDateTime.now().isBefore(targetTime)) {
            endAuction();
            return;
        }
        if (!UserSession.getInstance().isSeller()) {
            setBidControlsDisabled(false);
            hideMessage();
        }
        updateClockText();
    }

    private void setBidControlsDisabled(boolean disabled) {
        bidField.setDisable(disabled);
        plus10kButton.setDisable(disabled);
        plus50kButton.setDisable(disabled);
        plus100kButton.setDisable(disabled);
        placeBidButton.setDisable(disabled);
        updateAutoBidControls(disabled);
    }

    private void updateAutoBidControls(boolean disabled) {
        boolean unavailable = disabled || currentAuctionDto == null || savingAutoBid;
        autoBidMaxField.setDisable(unavailable);
        autoBidIncrementField.setDisable(unavailable);
        enableAutoBidButton.setDisable(unavailable);
        disableAutoBidButton.setDisable(unavailable || !autoBidEnabled);
    }

    private void displayAutoBidSettings(JsonObject settings) {
        autoBidEnabled = settings != null;
        autoBidMaxField.setText(autoBidEnabled ? settings.get("maxBid").getAsString() : "");
        autoBidIncrementField.setText(autoBidEnabled ? settings.get("increment").getAsString()
                : Long.toString(currentAuctionDto.stepPrice));
    }

    @FXML
    private void onEnableAutoBid() {
        Long maxBid = parseMoney(autoBidMaxField.getText());
        Long increment = parseMoney(autoBidIncrementField.getText());
        if (maxBid == null || increment == null || maxBid <= 0 || increment <= 0) {
            showMessage("Nhập ngân sách tối đa và bước tăng giá hợp lệ.");
            return;
        }
        saveAutoBid(true, maxBid, increment);
    }

    @FXML
    private void onDisableAutoBid() {
        saveAutoBid(false, 0, 0);
    }

    private void saveAutoBid(boolean enabled, long maxBid, long increment) {
        if (currentAuctionDto == null || savingAutoBid || roomStatus != AuctionStatus.RUNNING
                || isTargetReached() || UserSession.getInstance().isSeller()) return;
        AuctionItem item = currentItem;
        savingAutoBid = true;
        updateAutoBidControls(false);
        AuctionWebSocketClient.getInstance().setAutoBid(item.getId(), enabled, maxBid, increment)
                .whenComplete((res, err) -> Platform.runLater(() -> {
                    if (currentItem != item) return;
                    savingAutoBid = false;
                    if (err != null) {
                        showMessage("Lỗi kết nối server: " + err.getMessage());
                    } else if (!Boolean.TRUE.equals(res.ok)) {
                        showMessage(res.error != null ? res.error.message : "Không thể lưu cấu hình auto bid.");
                    } else {
                        displayAutoBidSettings(res.payload.getAsJsonObject().getAsJsonObject("autoBid"));
                        showMessage(enabled ? "Đã bật đấu giá tự động." : "Đã tắt đấu giá tự động.");
                    }
                    updateAutoBidControls(roomStatus != AuctionStatus.RUNNING || UserSession.getInstance().isSeller());
                }));
    }

    private static Long parseMoney(String value) {
        String digits = value == null ? "" : value.strip().replace(".", "").replace(",", "");
        if (digits.isEmpty()) return null;
        try {
            return Long.parseLong(digits);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    @FXML private void onAdd10k()   { fillBid(10_000); }
    @FXML private void onAdd50k()   { fillBid(50_000); }
    @FXML private void onAdd100k()  { fillBid(100_000); }

    private void fillBid(long step) {
        bidField.setText(String.valueOf(currentPrice + step));
        hideMessage();
    }

    @FXML
    private void onPlaceBid() {
        if (UserSession.getInstance().isSeller()) {
            showMessage("Người bán (Seller) không thể đặt giá.");
            return;
        }
        if (roomStatus != AuctionStatus.RUNNING || isTargetReached()) {
            showMessage("Phiên chưa mở hoặc đã kết thúc.");
            return;
        }

        String digits = bidField.getText() == null ? "" : bidField.getText().replaceAll("[^0-9]", "");
        if (digits.isEmpty()) {
            showMessage("Vui lòng nhập giá hợp lệ.");
            return;
        }

        long amount;
        try {
            amount = Long.parseLong(digits);
        } catch (NumberFormatException e) {
            showMessage("Số tiền quá lớn.");
            return;
        }

        if (amount <= currentPrice) {
            showMessage("Giá phải cao hơn giá hiện tại (" + MONEY.format(currentPrice) + " ₫).");
            return;
        }
        if (currentItem == null) return;

        placeBidButton.setDisable(true);
        AuctionWebSocketClient.getInstance().placeBid(currentItem.getId(), amount)
                .thenAccept(res -> Platform.runLater(() -> {
                    placeBidButton.setDisable(false);
                    if (Boolean.TRUE.equals(res.ok)) {
                        hideMessage();
                        bidField.clear();
                    } else {
                        String err = (res.error != null && res.error.message != null)
                                ? res.error.message
                                : "Đặt giá thất bại.";
                        showMessage(err);
                    }
                }))
                .exceptionally(ex -> {
                    Platform.runLater(() -> {
                        placeBidButton.setDisable(false);
                        showMessage("Lỗi kết nối server: " + ex.getMessage());
                    });
                    return null;
                });
    }

    private static LocalDateTime resolveTargetTimeFromDto(AuctionDTO dto, AuctionStatus status) {
        if (status == AuctionStatus.OPEN) return toLocalDateTime(dto.startTime);
        if (status == AuctionStatus.RUNNING) return toLocalDateTime(dto.endTime);
        if (status == AuctionStatus.FINISHED && dto.endTime > 0) {
            return toLocalDateTime(dto.endTime).plus(AuctionMapper.PAYMENT_GRACE);
        }
        return null;
    }

    private static LocalDateTime toLocalDateTime(long millis) {
        if (millis <= 0) return LocalDateTime.now();
        return Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDateTime();
    }

    private boolean isRoomLeader() {
        UserSession session = UserSession.getInstance();
        if (session.isSeller() || session.isAdmin()) return false;
        if (currentAuctionDto != null && currentAuctionDto.leaderId != null
                && session.getUserId() != null && !session.getUserId().isBlank()) {
            return session.getUserId().equals(currentAuctionDto.leaderId);
        }
        return currentItem != null && currentItem.isCurrentUserLeader();
    }

    private void updatePayButtonVisibility() {
        boolean showPay = roomStatus == AuctionStatus.FINISHED && isRoomLeader();
        payButton.setVisible(showPay);
        payButton.setManaged(showPay);
    }

    @FXML
    private void onPay() {
        if (roomStatus != AuctionStatus.FINISHED || !isRoomLeader()) return;
        PaymentAction.submit(payButton, currentItem, this::displayPaid);
    }

    private void displayPaid() {
        currentItem.setStatus(AuctionStatus.PAID);
        roomStatus = AuctionStatus.PAID;
        statusLabel.setText(AuctionStatus.PAID.getLabel());
        clockLabel.setText("00:00:00");
        stopTimelines();
        updatePayButtonVisibility();
        showMessage("Thanh toán thành công!");
        setBidControlsDisabled(true);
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
        cleanupRoom();
        SceneNavigator.goHome(exitButton);
    }

    private boolean isTargetReached() {
        return targetTime != null && !LocalDateTime.now().isBefore(targetTime);
    }

    private void endAuction() {
        roomStatus = AuctionStatus.FINISHED;
        statusLabel.setText(AuctionStatus.FINISHED.getLabel());
        setBidControlsDisabled(true);
        if (currentItem != null) {
            currentItem.setStatus(AuctionStatus.FINISHED);
        }
        if (currentAuctionDto != null && currentAuctionDto.endTime > 0) {
            targetTime = toLocalDateTime(currentAuctionDto.endTime).plus(AuctionMapper.PAYMENT_GRACE);
        } else {
            targetTime = LocalDateTime.now().plus(AuctionMapper.PAYMENT_GRACE);
        }
        updatePayButtonVisibility();
        showMessage(isRoomLeader()
                ? "Phiên kết thúc! Hãy nhấn Thanh toán trong vòng 5 phút."
                : "Phiên đã kết thúc. Đang chờ người dẫn đầu thanh toán.");
        updateClockText();
    }

    private void cancelForUnpaid() {
        roomStatus = AuctionStatus.CANCELLED;
        clockLabel.setText("00:00:00");
        statusLabel.setText(AuctionStatus.CANCELLED.getLabel());
        setBidControlsDisabled(true);
        stopTimelines();
        if (currentItem != null) {
            currentItem.setStatus(AuctionStatus.CANCELLED);
        }
        updatePayButtonVisibility();
        showMessage("Quá 5 phút chưa thanh toán — phiên đã bị hủy.");
    }

    public void close() {
        cleanupRoom();
    }

    private void cleanupRoom() {
        stopTimelines();
        AuctionWebSocketClient client = AuctionWebSocketClient.getInstance();
        client.setEventListener(null);
        if (currentItem != null) {
            client.unsubscribe(currentItem.getId());
            currentItem = null;
        }
    }

    private void stopTimelines() {
        if (clockTimeline != null) clockTimeline.stop();
    }
}
