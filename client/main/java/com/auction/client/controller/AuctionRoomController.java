package com.auction.client.controller;

import java.io.IOException;
import java.text.NumberFormat;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import com.auction.client.model.AuctionItem;
import com.auction.client.model.AuctionStatus;
import com.auction.client.util.AuctionMapper;
import com.auction.client.util.SceneNavigator;
import com.auction.client.util.UserSession;
import com.auction.client.websocket.AuctionWebSocketClient;
import com.auction.common.exception.DataAccessException;
import com.auction.common.model.Auction;
import com.auction.common.model.BidTransaction;
import com.auction.common.model.user.User;
import com.auction.common.protocol.dto.AuctionDTO;
import com.auction.common.protocol.dto.BidDTO;
import com.auction.common.util.AntiSniping;
import com.auction.server.dao.impl.AuctionDaoImpl;
import com.auction.server.dao.impl.BidDaoImpl;
import com.auction.server.dao.impl.UserDaoImpl;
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
    private final Map<String, String> userNameCache = new HashMap<>();
    private final Set<String> displayedBidIds = new HashSet<>();
    private final AuctionWebSocketClient socket = AuctionWebSocketClient.shared();
    private final AuctionDaoImpl auctionDao = new AuctionDaoImpl();
    private final BidDaoImpl bidDao = new BidDaoImpl();
    private final UserDaoImpl userDao = new UserDaoImpl();

    private AuctionItem currentItem;
    private Auction currentAuction;
    private AuctionStatus roomStatus = AuctionStatus.OPEN;
    private LocalDateTime targetTime;
    private long lastNotifiedExtension;
    private double currentPrice;
    private Timeline clockTimeline;
    private Timeline syncTimeline;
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

        loadAuctionState(item);
        loadBidHistory(item.getId());
        applyRoomState();
        if (!roomStatus.isSettled()) {
            subscribeToRoom(item.getId());
        }
    }

    private void subscribeToRoom(String auctionId) {
        Runnable listener = socket.addBidListener(bid -> Platform.runLater(() -> onBidPlaced(bid)));
        removeBidListener = listener;
        socket.subscribe(auctionId).whenComplete((snapshot, error) -> Platform.runLater(() -> {
            if (removeBidListener != listener) {
                return;
            }
            if (error != null) {
                startDbSync();
                showMessage(AuctionWebSocketClient.describeError(error));
                return;
            }
            subscribed = true;
            applySnapshot(snapshot);
            if (!roomStatus.isSettled()) startDbSync();
        }));
    }

    private void applySnapshot(AuctionDTO snapshot) {
        Auction state = new Auction();
        state.setStatus(com.auction.common.model.AuctionStatus.valueOf(snapshot.status));
        state.setStartTime(fromEpoch(snapshot.startTime));
        state.setEndTime(fromEpoch(snapshot.endTime));
        roomStatus = AuctionMapper.resolveStatus(state);
        targetTime = resolveTargetTime(state, roomStatus);
        currentItem.setStatus(roomStatus);
        statusLabel.setText(roomStatus.getLabel());
        String name = resolveUserName(snapshot.leaderId);
        updateLeader(snapshot.leaderId, name != null ? name : snapshot.leaderName, snapshot.currentPrice);
        stopTimelines();
        applyRoomState();
    }

    private void loadAuctionState(AuctionItem fallbackItem) {
        currentAuction = null;
        try {
            currentAuction = auctionDao.findById(fallbackItem.getId());
        } catch (DataAccessException e) {
            showMessage("Không thể tải thông tin phiên từ DB: " + e.getMessage());
        }

        if (currentAuction != null) {
            currentPrice = Math.max(0, currentAuction.getCurrentPrice());
            roomStatus = AuctionMapper.resolveStatus(currentAuction);
            targetTime = resolveTargetTime(currentAuction, roomStatus);

            String leader = resolveUserName(currentAuction.getCurrentWinnerId());
            if (leader == null || leader.isBlank()) {
                leader = fallbackItem.getLeaderName();
            }
            fallbackItem.setStatus(roomStatus);
            if (currentAuction.getCurrentWinnerId() != null) {
                fallbackItem.setLeaderId(currentAuction.getCurrentWinnerId());
            }
            if (leader != null) {
                fallbackItem.setLeaderName(leader);
            }
            AuctionMapper.syncExpiredStatusIfNeeded(currentAuction, roomStatus);
            leaderNameLabel.setText(leader != null && !leader.isBlank() ? leader : "Chưa có");
        } else {
            currentPrice = Math.max(0, fallbackItem.getCurrentHighestBid());
            roomStatus = fallbackItem.getStatus();
            long seconds = Math.max(fallbackItem.getRemainingSeconds(), 0);
            targetTime = LocalDateTime.now().plusSeconds(Math.max(seconds, 1));
            String leader = fallbackItem.getLeaderName();
            leaderNameLabel.setText(leader != null && !leader.isBlank() ? leader : "Chưa có");
        }

        statusLabel.setText(roomStatus.getLabel());
        leaderPriceLabel.setText(MONEY.format(currentPrice) + " ₫");
    }

    private void loadBidHistory(String auctionId) {
        try {
            for (BidTransaction bid : bidDao.findByAuctionId(auctionId)) {
                if (displayedBidIds.add(bid.getId())) {
                    appendBidToView(resolveUserName(bid.getBidderId()), bid.getBidAmount(), bid.getBidTime());
                }
            }
        } catch (DataAccessException e) {
            System.err.println("[AuctionRoomController] Lỗi tải lịch sử bid: " + e.getMessage());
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
            String name = resolveUserName(bid.bidderId);
            if (name == null) name = bid.bidderName;
            appendBidToView(name, bid.amount, fromEpoch(bid.timestamp));
            updateLeader(bid.bidderId, name, bid.amount);
        }
        if (roomStatus == AuctionStatus.RUNNING && bid.endTime != 0) {
            LocalDateTime endTime = fromEpoch(bid.endTime);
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
        if (currentAuction != null) {
            currentAuction.setCurrentWinnerId(bidderId);
        }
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
        clockLabel.setText(String.format("%02d:%02d:%02d",
                left.toHours(), left.toMinutesPart(), left.toSecondsPart()));
    }

    private void transitionToRunning() {
        roomStatus = AuctionStatus.RUNNING;
        statusLabel.setText(AuctionStatus.RUNNING.getLabel());
        if (currentAuction != null) {
            targetTime = currentAuction.getEndTime();
            if (currentAuction.getStatus() == com.auction.common.model.AuctionStatus.OPEN) {
                AuctionMapper.syncExpiredStatusIfNeeded(currentAuction, AuctionStatus.RUNNING);
            }
        }
        if (targetTime == null || !LocalDateTime.now().isBefore(targetTime)) {
            endAuction();
            return;
        }
        if (!UserSession.getInstance().isSeller()) {
            refreshBidControls();
            hideMessage();
        }
        updateClockText();
    }

    private void startDbSync() {
        if (currentAuction == null) return;
        syncTimeline = new Timeline(new KeyFrame(Duration.seconds(2), e -> syncFromDb()));
        syncTimeline.setCycleCount(Timeline.INDEFINITE);
        syncTimeline.play();
    }

    private void syncFromDb() {
        if (currentAuction == null) return;
        if (subscribed && !socket.isConnected()) {
            subscribed = false;
            refreshBidControls();
            showMessage("Mất kết nối với máy chủ đấu giá. Hãy đăng nhập lại.");
        }
        try {
            loadBidHistory(currentAuction.getId());
            Auction fresh = auctionDao.findById(currentAuction.getId());
            if (fresh == null) return;
            currentAuction = fresh;
            if (roomStatus == AuctionStatus.RUNNING
                    && AntiSniping.wasExtended(targetTime, fresh.getEndTime())) {
                targetTime = fresh.getEndTime();
            }

            AuctionStatus freshStatus = AuctionMapper.resolveStatus(fresh);
            if (freshStatus != roomStatus) {
                roomStatus = freshStatus;
                targetTime = resolveTargetTime(fresh, freshStatus);
                statusLabel.setText(roomStatus.getLabel());
                if (currentItem != null) currentItem.setStatus(roomStatus);
                updatePayButtonVisibility();
                if (roomStatus == AuctionStatus.FINISHED) {
                    setBidControlsDisabled(true);
                    showMessage(isRoomLeader()
                            ? "Phiên kết thúc! Hãy nhấn Thanh toán trong vòng 5 phút."
                            : "Phiên đã kết thúc. Đang chờ người dẫn đầu thanh toán.");
                } else if (roomStatus != AuctionStatus.OPEN && roomStatus != AuctionStatus.RUNNING) {
                    stopTimelines();
                    clockLabel.setText("00:00:00");
                    setBidControlsDisabled(true);
                    showMessage(roomStatus == AuctionStatus.PAID
                            ? "Phiên đã thanh toán thành công."
                            : "Phiên không còn nhận giá.");
                } else if (roomStatus == AuctionStatus.RUNNING && !UserSession.getInstance().isSeller()) {
                    refreshBidControls();
                    hideMessage();
                }
            }

            updateLeader(fresh.getCurrentWinnerId(), resolveUserName(fresh.getCurrentWinnerId()), fresh.getCurrentPrice());
        } catch (DataAccessException ignored) {
        }
    }

    private void setBidControlsDisabled(boolean disabled) {
        bidField.setDisable(disabled);
        plus10kButton.setDisable(disabled);
        plus50kButton.setDisable(disabled);
        plus100kButton.setDisable(disabled);
        placeBidButton.setDisable(disabled);
    }

    private void refreshBidControls() {
        setBidControlsDisabled(!subscribed || !socket.isConnected() || bidPending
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
        socket.placeBid(currentItem.getId(), amount).whenComplete((bid, error) -> Platform.runLater(() -> {
            if (removeBidListener != listener) {
                return;
            }
            bidPending = false;
            refreshBidControls();
            if (error != null) {
                showMessage(AuctionWebSocketClient.describeError(error));
            } else {
                bidField.clear();
            }
        }));
    }

    private String resolveUserName(String userId) {
        if (userId == null || userId.isBlank()) return null;
        if (userNameCache.containsKey(userId)) return userNameCache.get(userId);
        try {
            User user = userDao.findById(userId);
            if (user != null) {
                String name = (user.getFullName() != null && !user.getFullName().isBlank())
                        ? user.getFullName()
                        : user.getUsername();
                userNameCache.put(userId, name);
                return name;
            }
        } catch (DataAccessException ignored) {}
        return null;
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
        UserSession session = UserSession.getInstance();
        if (session.isSeller() || session.isAdmin()) return false;
        if (currentAuction != null && currentAuction.getCurrentWinnerId() != null
                && session.getUserId() != null && !session.getUserId().isBlank()) {
            return session.getUserId().equals(currentAuction.getCurrentWinnerId());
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
        String auctionId = currentAuction != null ? currentAuction.getId()
                : (currentItem != null ? currentItem.getId() : null);
        if (!AuctionMapper.updateStatusInDb(auctionId, AuctionStatus.PAID)) {
            showMessage("Không thể cập nhật thanh toán.");
            return;
        }
        if (currentAuction != null) {
            currentAuction.setStatus(com.auction.common.model.AuctionStatus.PAID);
        }
        if (currentItem != null) {
            currentItem.setStatus(AuctionStatus.PAID);
        }
        roomStatus = AuctionStatus.PAID;
        statusLabel.setText(AuctionStatus.PAID.getLabel());
        clockLabel.setText("00:00:00");
        stopTimelines();
        updatePayButtonVisibility();
        showMessage("Thanh toán thành công!");
        SceneNavigator.showInfo("Thanh toán", "Thanh toán thành công!");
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

    private void endAuction() {
        if (currentAuction != null) {
            try {
                Auction fresh = auctionDao.findById(currentAuction.getId());
                if (fresh != null) {
                    currentAuction = fresh;
                    if (AuctionMapper.mapStatus(fresh.getStatus()).isSettled()) {
                        syncFromDb();
                        return;
                    }
                    if (fresh.getEndTime().isAfter(LocalDateTime.now())) {
                        targetTime = fresh.getEndTime();
                        return;
                    }
                    if (!AuctionMapper.syncExpiredStatusIfNeeded(fresh, AuctionStatus.FINISHED)) {
                        return;
                    }
                }
            } catch (DataAccessException ignored) {}
        }
        roomStatus = AuctionStatus.FINISHED;
        statusLabel.setText(AuctionStatus.FINISHED.getLabel());
        setBidControlsDisabled(true);
        if (currentItem != null) {
            currentItem.setStatus(AuctionStatus.FINISHED);
        }
        if (currentAuction != null) {
            targetTime = currentAuction.getEndTime() != null
                    ? currentAuction.getEndTime().plus(AuctionMapper.PAYMENT_GRACE)
                    : LocalDateTime.now().plus(AuctionMapper.PAYMENT_GRACE);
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
        if (currentAuction != null
                && !AuctionMapper.syncExpiredStatusIfNeeded(currentAuction, AuctionStatus.CANCELLED)) {
            syncFromDb();
            return;
        }
        roomStatus = AuctionStatus.CANCELLED;
        clockLabel.setText("00:00:00");
        statusLabel.setText(AuctionStatus.CANCELLED.getLabel());
        setBidControlsDisabled(true);
        stopTimelines();
        if (currentItem != null) {
            currentItem.setStatus(AuctionStatus.CANCELLED);
        }
        if (currentAuction == null && currentItem != null) {
            AuctionMapper.updateStatusInDb(currentItem.getId(), AuctionStatus.CANCELLED);
        }
        updatePayButtonVisibility();
        showMessage("Quá 5 phút chưa thanh toán — phiên đã bị hủy.");
    }

    private void stopTimelines() {
        if (clockTimeline != null) clockTimeline.stop();
        if (syncTimeline != null)  syncTimeline.stop();
    }

    private void closeRoom() {
        stopTimelines();
        extensionNotice.stop();
        lastNotifiedExtension = 0;
        if (removeBidListener != null) {
            removeBidListener.run();
            removeBidListener = null;
            if (socket.isConnected()) {
                socket.unsubscribe(currentItem.getId());
            }
        }
        subscribed = false;
        bidPending = false;
    }
}
