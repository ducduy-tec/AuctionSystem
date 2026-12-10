package com.auction.client.controller;

import java.io.IOException;
import java.text.NumberFormat;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import com.auction.client.model.AuctionItem;
import com.auction.client.model.AuctionStatus;
import com.auction.client.util.AuctionMapper;
import com.auction.client.service.AuctionService;
import com.auction.client.websocket.AuctionWebSocketClient;
import com.auction.client.service.BidService;
import com.auction.client.util.FxRequests;
import com.auction.client.util.SceneNavigator;
import com.auction.client.util.UserSession;
import com.auction.common.model.Auction;
import com.auction.common.protocol.dto.AuctionDTO;
import com.auction.common.protocol.dto.BidDTO;
import com.auction.common.util.AntiSniping;
import javafx.animation.KeyFrame;
import javafx.animation.PauseTransition;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.scene.chart.LineChart;
import javafx.scene.chart.XYChart;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.TextField;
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
    @FXML private Button payButton;

    private final XYChart.Series<String, Number> priceSeries = new XYChart.Series<>();
    private final PauseTransition extensionNotice = new PauseTransition(Duration.seconds(4));
    private final Set<String> displayedBidIds = new HashSet<>();

    private AuctionItem currentItem;
    private boolean refreshingStatus;
    private AuctionStatus roomStatus = AuctionStatus.OPEN;
    private LocalDateTime targetTime;
    private long lastNotifiedExtension;
    private long clockOffsetMillis;
    private double currentPrice;
    private Timeline clockTimeline;
    private Runnable removeStatusListener;
    private final List<Runnable> waitingForSnapshot = new ArrayList<>();
    private int roomGeneration;
    private Runnable removeBidListener;
    private boolean subscribed;
    private boolean bidPending;

    @FXML
    private void initialize() {
        roomNameLabel.setText("Phòng đấu giá");
        statusLabel.setText("ĐANG DIỄN RA");
        priceSeries.setName("Giá cao nhất");
        priceChart.setAnimated(false);
        priceChart.getData().add(priceSeries);

        extensionNotice.setOnFinished(event -> hideMessage());
        hideMessage();
        bidField.textProperty().addListener((obs, oldVal, newVal) -> hideMessage());
        clockLabel.sceneProperty().addListener((obs, oldScene, newScene) -> {
            if (newScene == null) closeRoom();
        });
    }

    public void open(AuctionItem item) {
        closeRoom();
        this.currentItem = item;
        displayedBidIds.clear();
        roomNameLabel.setText(item.getName());

        historyListView.getItems().clear();
        priceSeries.getData().clear();

        setBidControlsDisabled(true);
        payButton.setVisible(false);
        payButton.setManaged(false);
        showMessage("Đang tải phiên đấu giá…");
        subscribeToRoom(item.getId());
    }

    private void subscribeToRoom(String auctionId) {
        int generation = roomGeneration;
        Runnable listener = BidService.onBid(bid -> {
            if (auctionId.equals(bid.auctionId)) dispatchRoomEvent(generation, () -> onBidPlaced(bid));
        });
        removeBidListener = listener;
        removeStatusListener = AuctionService.onStatus(snapshot -> {
            if (auctionId.equals(snapshot.id)) dispatchRoomEvent(generation, () -> applySnapshot(snapshot));
        });
        FxRequests.display(AuctionService.subscribe(auctionId), snapshot -> {
            if (removeBidListener != listener) return;
            subscribed = true;
            applySnapshot(snapshot);
            waitingForSnapshot.forEach(Runnable::run);
            waitingForSnapshot.clear();
        }, error -> {
            if (removeBidListener == listener) {
                closeRoom();
                showMessage(error);
            }
        });
    }

    private void dispatchRoomEvent(int generation, Runnable event) {
        Platform.runLater(() -> {
            if (generation != roomGeneration) return;
            if (subscribed) event.run();
            else waitingForSnapshot.add(event);
        });
    }

    private void applySnapshot(AuctionDTO snapshot) {
        Auction state = AuctionMapper.auction(snapshot);
        roomStatus = AuctionMapper.mapStatus(state.getStatus());
        clockOffsetMillis = snapshot.serverTime == 0 ? 0 : System.currentTimeMillis() - snapshot.serverTime;
        targetTime = resolveTargetTime(state, roomStatus);
        if (targetTime != null) targetTime = targetTime.plus(java.time.Duration.ofMillis(clockOffsetMillis));
        if (snapshot.history != null) {
            for (BidDTO bid : snapshot.history) {
                if (displayedBidIds.add(bid.id)) appendBidToView(bid.bidderName, bid.amount, fromEpoch(bid.timestamp));
            }
        }
        currentItem.setStatus(roomStatus);
        statusLabel.setText(roomStatus.getLabel());
        updateLeader(snapshot.leaderId, snapshot.leaderName, snapshot.currentPrice);
        stopTimelines();
        applyRoomState();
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
                refreshBidControls();
                hideMessage();
            }
            return;
        }

        if (roomStatus == AuctionStatus.OPEN) {
            startClock();
            setBidControlsDisabled(true);
            showMessage(isSeller
                    ? "Người bán (Seller) không thể đặt giá."
                    : "Phiên chưa mở. Chưa thể đặt giá.");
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

    private void onBidPlaced(BidDTO bid) {
        if (!subscribed || currentItem == null || !currentItem.getId().equals(bid.auctionId)) {
            return;
        }
        if (displayedBidIds.add(bid.id)) {
            String name = bid.bidderName;
            appendBidToView(name, bid.amount, fromEpoch(bid.timestamp));
            updateLeader(bid.bidderId, name, bid.amount);
        }
        if (roomStatus == AuctionStatus.RUNNING && bid.endTime != 0) {
            LocalDateTime endTime = fromEpoch(bid.endTime + clockOffsetMillis);
            if (AntiSniping.wasExtended(targetTime, endTime)) {
                targetTime = endTime;
                updateClockText();
            }
            if (bid.extended && bid.endTime > lastNotifiedExtension && endTime.isAfter(LocalDateTime.now())) {
                lastNotifiedExtension = bid.endTime;
                showMessage(AntiSniping.MESSAGE);
                extensionNotice.playFromStart();
            }
        }
        refreshBidControls();
    }

    private void updateLeader(String bidderId, String name, double amount) {
        currentPrice = amount;
        leaderPriceLabel.setText(MONEY.format(amount) + " ₫");
        leaderNameLabel.setText(name != null && !name.isBlank() ? name : "Chưa có");
        currentItem.setLeaderId(bidderId);
        currentItem.setLeaderName(name);
        updatePayButtonVisibility();
    }

    private static LocalDateTime fromEpoch(long timestamp) {
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(timestamp), ZoneId.systemDefault());
    }

    private void appendBidToView(String bidderName, double amount, LocalDateTime time) {
        String displayName = (bidderName != null && !bidderName.isBlank()) ? bidderName : "Ẩn danh";
        String t = time.format(TIME_FMT);
        historyListView.getItems().add(0, t + "  " + displayName + "  " + MONEY.format(amount) + " ₫");

        priceSeries.getData().add(new XYChart.Data<>(t, amount));
        if (priceSeries.getData().size() > MAX_CHART_POINTS) {
            priceSeries.getData().remove(0);
        }
    }

    private void startClock() {
        clockLabel.setText("00:00:00");
        if (!isTargetReached()) updateClockText();
        clockTimeline = new Timeline(new KeyFrame(Duration.seconds(1), e -> updateClockText()));
        clockTimeline.setCycleCount(Timeline.INDEFINITE);
        clockTimeline.play();
    }

    private void updateClockText() {
        if (subscribed && !AuctionWebSocketClient.shared().isConnected()) {
            subscribed = false;
            refreshBidControls();
            payButton.setDisable(true);
            showMessage("Mất kết nối với máy chủ đấu giá. Hãy đăng nhập lại.");
            stopTimelines();
            return;
        }
        if (targetTime == null) {
            clockLabel.setText("00:00:00");
            return;
        }
        java.time.Duration left = java.time.Duration.between(LocalDateTime.now(), targetTime);
        if (left.isNegative() || left.isZero()) {
            clockLabel.setText("00:00:00");
            if (!refreshingStatus && subscribed) {
                refreshingStatus = true;
                Runnable listener = removeBidListener;
                FxRequests.display(AuctionService.get(currentItem.getId()), dto -> {
                    if (listener != removeBidListener) return;
                    refreshingStatus = false;
                    applySnapshot(dto);
                }, error -> {
                    if (listener != removeBidListener) return;
                    refreshingStatus = false;
                    showMessage(error);
                });
            }
            return;
        }
        clockLabel.setText(String.format("%02d:%02d:%02d",
                left.toHours(), left.toMinutesPart(), left.toSecondsPart()));
    }

    private void setBidControlsDisabled(boolean disabled) {
        bidField.setDisable(disabled);
        plus10kButton.setDisable(disabled);
        plus50kButton.setDisable(disabled);
        plus100kButton.setDisable(disabled);
        placeBidButton.setDisable(disabled);
    }

    private void refreshBidControls() {
        setBidControlsDisabled(!subscribed || !AuctionWebSocketClient.shared().isConnected() || bidPending
                || !UserSession.getInstance().isBidder() || roomStatus != AuctionStatus.RUNNING || isTargetReached());
    }

    @FXML private void onAdd10k()   { fillBid(10_000); }
    @FXML private void onAdd50k()   { fillBid(50_000); }
    @FXML private void onAdd100k()  { fillBid(100_000); }

    private void fillBid(long step) {
        bidField.setText(String.valueOf((long) Math.ceil(currentPrice + step)));
        hideMessage();
    }

    @FXML
    private void onPlaceBid() {
        if (!subscribed || bidPending || !UserSession.getInstance().isBidder()
                || roomStatus != AuctionStatus.RUNNING || isTargetReached()) {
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

        hideMessage();
        bidPending = true;
        refreshBidControls();
        Runnable listener = removeBidListener;
        FxRequests.display(BidService.placeBid(currentItem.getId(), amount), bid -> {
            if (removeBidListener != listener) return;
            bidPending = false;
            refreshBidControls();
            bidField.clear();
        }, error -> {
            if (removeBidListener != listener) return;
            bidPending = false;
            refreshBidControls();
            showMessage(error);
        });
    }

    private static LocalDateTime resolveTargetTime(Auction auction, AuctionStatus status) {
        if (status == AuctionStatus.OPEN) return auction.getStartTime();
        if (status == AuctionStatus.RUNNING) return auction.getEndTime();
        if (status == AuctionStatus.FINISHED && auction.getEndTime() != null) {
            return auction.getEndTime().plus(AuctionMapper.PAYMENT_GRACE);
        }
        return null;
    }

    private boolean isRoomLeader() {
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
        payButton.setDisable(true);
        Runnable listener = removeBidListener;
        FxRequests.display(AuctionService.pay(currentItem.getId()), result -> {
            if (listener == removeBidListener) {
                payButton.setDisable(false);
                SceneNavigator.showInfo("Thanh toán", "Thanh toán thành công!");
            }
        }, error -> {
            if (listener == removeBidListener) {
                payButton.setDisable(false);
                showMessage(error);
            }
        });
    }

    private void showMessage(String text) {
        extensionNotice.stop();
        messageLabel.setText(text);
        messageLabel.setVisible(true);
        messageLabel.setManaged(true);
    }

    private void hideMessage() {
        extensionNotice.stop();
        messageLabel.setText("");
        messageLabel.setVisible(false);
        messageLabel.setManaged(false);
    }

    @FXML
    private void onExit() throws IOException {
        SceneNavigator.goHome(exitButton);
    }

    private boolean isTargetReached() {
        return targetTime != null && !LocalDateTime.now().isBefore(targetTime);
    }

    private void stopTimelines() {
        if (clockTimeline != null) clockTimeline.stop();

    }

    private void closeRoom() {
        roomGeneration++;
        waitingForSnapshot.clear();
        stopTimelines();
        extensionNotice.stop();
        lastNotifiedExtension = 0;
        refreshingStatus = false;
        if (removeStatusListener != null) {
            removeStatusListener.run();
            removeStatusListener = null;
        }
        if (removeBidListener != null) {
            removeBidListener.run();
            removeBidListener = null;
            if (AuctionWebSocketClient.shared().isConnected()) {
                AuctionService.unsubscribe(currentItem.getId());
            }
        }
        subscribed = false;
        bidPending = false;
    }
}
