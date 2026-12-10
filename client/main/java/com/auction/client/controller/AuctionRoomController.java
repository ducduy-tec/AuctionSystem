package com.auction.client.controller;

import java.io.IOException;
import java.text.NumberFormat;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.auction.client.model.AuctionItem;
import com.auction.client.model.AuctionStatus;
import com.auction.client.util.AntiSniping;
import com.auction.client.util.AuctionMapper;
import com.auction.client.util.SceneNavigator;
import com.auction.client.util.UserSession;
import com.auction.common.exception.DataAccessException;
import com.auction.common.dto.BidUpdateEvent;
import com.auction.common.model.AutoBid;
import com.auction.common.model.Auction;
import com.auction.common.model.BidTransaction;
import com.auction.common.model.user.User;
import com.auction.server.dao.impl.AuctionDaoImpl;
import com.auction.server.dao.impl.BidDaoImpl;
import com.auction.server.dao.impl.UserDaoImpl;
import com.auction.server.service.AutoBidService;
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
    @FXML private TextField autoBidMaxField;
    @FXML private TextField autoBidIncrementField;
    @FXML private Button enableAutoBidButton;
    @FXML private Button disableAutoBidButton;

    private final XYChart.Series<String, Number> priceSeries = new XYChart.Series<>();
    private final Map<String, String> userNameCache = new HashMap<>();
    private final AuctionDaoImpl auctionDao = new AuctionDaoImpl();
    private final BidDaoImpl bidDao = new BidDaoImpl();
    private final UserDaoImpl userDao = new UserDaoImpl();
    private final AutoBidService autoBidService = new AutoBidService();

    private AuctionItem currentItem;
    private Auction currentAuction;
    private AuctionStatus roomStatus = AuctionStatus.OPEN;
    private LocalDateTime targetTime;
    private AutoBid currentAutoBid;
    private long currentPrice = 0;
    private int loadedBidCount = 0;
    private Timeline clockTimeline;
    private Timeline syncTimeline;

    @FXML
    private void initialize() {
        roomNameLabel.setText("Phòng đấu giá");
        statusLabel.setText("ĐANG DIỄN RA");
        priceSeries.setName("Giá cao nhất");
        priceChart.setAnimated(false);
        priceChart.getData().add(priceSeries);

        hideMessage();
        bidField.textProperty().addListener((obs, oldVal, newVal) -> hideMessage());
        autoBidMaxField.textProperty().addListener((obs, oldVal, newVal) -> hideMessage());
        autoBidIncrementField.textProperty().addListener((obs, oldVal, newVal) -> hideMessage());
        clockLabel.sceneProperty().addListener((obs, oldScene, newScene) -> {
            if (newScene == null) stopTimelines();
        });
    }

    public void open(AuctionItem item) {
        stopTimelines();
        this.currentItem = item;
        this.loadedBidCount = 0;
        roomNameLabel.setText(item.getName());

        historyListView.getItems().clear();
        priceSeries.getData().clear();

        loadAuctionState(item);
        loadAutoBidSettings();
        loadBidHistory(item.getId());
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
            currentPrice = Math.max(0L, (long) currentAuction.getCurrentPrice());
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
            currentPrice = Math.max(0L, (long) fallbackItem.getCurrentHighestBid());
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
            List<BidTransaction> bids = bidDao.findByAuctionId(auctionId);
            for (BidTransaction bid : bids) {
                appendBidToView(
                        resolveUserName(bid.getBidderId()),
                        (long) bid.getBidAmount(),
                        bid.getBidTime());
            }
            loadedBidCount = bids.size();
        } catch (DataAccessException e) {
            System.err.println("[AuctionRoomController] Lỗi tải lịch sử bid: " + e.getMessage());
        }
    }

    private void applyRoomState() {
        boolean isSeller = UserSession.getInstance().isSeller();
        updatePayButtonVisibility();

        if (roomStatus == AuctionStatus.RUNNING) {
            startClock();
            startDbSync();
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
            startClock();
            startDbSync();
            setBidControlsDisabled(true);
            showMessage(isSeller
                    ? "Người bán (Seller) không thể đặt giá."
                    : "Phiên chưa mở. Chưa thể đặt giá.");
            return;
        }

        if (roomStatus == AuctionStatus.FINISHED) {
            setBidControlsDisabled(true);
            startClock();
            startDbSync();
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
            appendBidToView(bidderName, amount, time);
        });
    }

    private void appendBidToView(String bidderName, long amount, LocalDateTime time) {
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
                currentAuction.setStatus(com.auction.common.model.AuctionStatus.RUNNING);
                try {
                    auctionDao.update(currentAuction);
                } catch (DataAccessException ignored) {}
            }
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

    private void startDbSync() {
        if (currentAuction == null) return;
        syncTimeline = new Timeline(new KeyFrame(Duration.seconds(2), e -> syncFromDb()));
        syncTimeline.setCycleCount(Timeline.INDEFINITE);
        syncTimeline.play();
    }

    private void syncFromDb() {
        if (currentAuction == null) return;
        try {
            Auction fresh = auctionDao.findById(currentAuction.getId());
            if (fresh == null) return;
            boolean bidStateChanged = Double.compare(fresh.getCurrentPrice(), currentAuction.getCurrentPrice()) != 0
                    || !java.util.Objects.equals(fresh.getCurrentWinnerId(), currentAuction.getCurrentWinnerId());
            if (bidStateChanged && fresh.getStatus() == com.auction.common.model.AuctionStatus.RUNNING) {
                BidUpdateEvent update = autoBidService.processAfterBid(fresh.getId());
                if (!update.getNewBids().isEmpty()) {
                    Auction updated = auctionDao.findById(fresh.getId());
                    if (updated != null) fresh = updated;
                }
            }
            LocalDateTime oldEnd = currentAuction.getEndTime();
            currentAuction = fresh;
            if (roomStatus == AuctionStatus.RUNNING
                    && AntiSniping.wasExtended(oldEnd, fresh.getEndTime())) {
                targetTime = fresh.getEndTime();
                showMessage("phiên được gia hạn thêm 30 giây.");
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
                    setBidControlsDisabled(false);
                    hideMessage();
                }
            }

            List<BidTransaction> bids = bidDao.findByAuctionId(fresh.getId());
            if (bids.size() > loadedBidCount) {
                for (int i = loadedBidCount; i < bids.size(); i++) {
                    BidTransaction bid = bids.get(i);
                    appendBidToView(
                            resolveUserName(bid.getBidderId()),
                            (long) bid.getBidAmount(),
                            bid.getBidTime());
                }
                loadedBidCount = bids.size();
            }

            currentPrice = Math.max(0L, (long) fresh.getCurrentPrice());
            leaderPriceLabel.setText(MONEY.format(currentPrice) + " ₫");
            String leader = resolveUserName(fresh.getCurrentWinnerId());
            if (leader != null && !leader.isBlank()) {
                leaderNameLabel.setText(leader);
                if (currentItem != null) {
                    currentItem.setLeaderId(fresh.getCurrentWinnerId());
                    currentItem.setLeaderName(leader);
                    updatePayButtonVisibility();
                }
            }
        } catch (DataAccessException ignored) {
        }
    }

    private void setBidControlsDisabled(boolean disabled) {
        bidField.setDisable(disabled);
        plus10kButton.setDisable(disabled);
        plus50kButton.setDisable(disabled);
        plus100kButton.setDisable(disabled);
        placeBidButton.setDisable(disabled);
        autoBidMaxField.setDisable(disabled);
        autoBidIncrementField.setDisable(disabled);
        enableAutoBidButton.setDisable(disabled);
        disableAutoBidButton.setDisable(disabled || currentAutoBid == null);
    }

    private void loadAutoBidSettings() {
        currentAutoBid = null;
        autoBidMaxField.clear();
        double defaultIncrement = currentAuction == null ? 0 : currentAuction.getStepPrice();
        autoBidIncrementField.setText(defaultIncrement > 0 ? String.valueOf((long) defaultIncrement) : "");

        String bidderId = UserSession.getInstance().getUserId();
        if (currentAuction != null && bidderId != null && !bidderId.isBlank()) {
            try {
                currentAutoBid = autoBidService.getAutoBid(currentAuction.getId(), bidderId);
                if (currentAutoBid != null) {
                    autoBidMaxField.setText(String.valueOf((long) currentAutoBid.getMaxBid()));
                    autoBidIncrementField.setText(String.valueOf((long) currentAutoBid.getIncrement()));
                }
            } catch (DataAccessException e) {
                showMessage("Không thể tải cấu hình auto bid: " + e.getMessage());
            }
        }
        setBidControlsDisabled(roomStatus != AuctionStatus.RUNNING || UserSession.getInstance().isSeller());
    }

    @FXML
    private void onEnableAutoBid() {
        if (UserSession.getInstance().isSeller()) {
            showMessage("Người bán không thể bật auto bid.");
            return;
        }
        if (currentAuction == null || roomStatus != AuctionStatus.RUNNING || isTargetReached()) {
            showMessage("Chỉ có thể bật auto bid khi phiên đang diễn ra.");
            return;
        }
        String bidderId = UserSession.getInstance().getUserId();
        if (bidderId == null || bidderId.isBlank()) {
            showMessage("Không xác định được tài khoản. Vui lòng đăng nhập lại.");
            return;
        }

        Long maxBid = parseMoney(autoBidMaxField.getText());
        Long increment = parseMoney(autoBidIncrementField.getText());
        if (maxBid == null || increment == null || maxBid <= 0 || increment <= 0) {
            showMessage("Nhập mức tối đa và bước tăng auto bid hợp lệ.");
            return;
        }

        try {
            BidUpdateEvent update = autoBidService.enableAutoBid(
                    currentAuction.getId(), bidderId, maxBid, increment);
            currentAutoBid = autoBidService.getAutoBid(currentAuction.getId(), bidderId);
            showNewBids(update.getNewBids());
            refreshAuctionAfterAutoBids();
            showMessage("Đã bật auto bid với giới hạn " + MONEY.format(maxBid) + " ₫.");
        } catch (DataAccessException e) {
            showMessage(e.getMessage());
        } catch (RuntimeException e) {
            showMessage(e.getMessage());
        }
        setBidControlsDisabled(roomStatus != AuctionStatus.RUNNING || UserSession.getInstance().isSeller());
    }

    @FXML
    private void onDisableAutoBid() {
        String bidderId = UserSession.getInstance().getUserId();
        if (currentAuction == null || bidderId == null || bidderId.isBlank()) {
            showMessage("Không thể tắt auto bid khi chưa xác định phiên hoặc tài khoản.");
            return;
        }
        try {
            autoBidService.disableAutoBid(currentAuction.getId(), bidderId);
            currentAutoBid = null;
            autoBidMaxField.clear();
            autoBidIncrementField.setText(String.valueOf((long) currentAuction.getStepPrice()));
            showMessage("Đã tắt auto bid.");
        } catch (DataAccessException e) {
            showMessage(e.getMessage());
        }
        setBidControlsDisabled(roomStatus != AuctionStatus.RUNNING || UserSession.getInstance().isSeller());
    }

    private static Long parseMoney(String value) {
        String digits = value == null ? "" : value.replaceAll("[^0-9]", "");
        if (digits.isEmpty()) return null;
        try {
            return Long.parseLong(digits);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private void showNewBids(List<BidTransaction> bids) {
        if (bids == null) return;
        for (BidTransaction bid : bids) {
            loadedBidCount++;
            String name = resolveUserName(bid.getBidderId());
            if (name == null || name.isBlank()) name = "Ẩn danh";
            onNewBid(name, (long) bid.getBidAmount(), bid.getBidTime());
        }
    }

    private void refreshAuctionAfterAutoBids() {
        if (currentAuction == null) return;
        try {
            Auction fresh = auctionDao.findById(currentAuction.getId());
            if (fresh == null) return;
            currentAuction = fresh;
            currentPrice = Math.max(0L, (long) fresh.getCurrentPrice());
            targetTime = fresh.getEndTime();
            if (currentItem != null) {
                currentItem.setLeaderId(fresh.getCurrentWinnerId());
                currentItem.setLeaderName(resolveUserName(fresh.getCurrentWinnerId()));
            }
            updateClockText();
        } catch (DataAccessException e) {
            showMessage("Không thể tải lại giá sau auto bid: " + e.getMessage());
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
        if (currentAuction != null && currentAuction.getStepPrice() > 0
                && amount < currentPrice + (long) currentAuction.getStepPrice()) {
            showMessage("Mức đặt tối thiểu là "
                    + MONEY.format(currentPrice + (long) currentAuction.getStepPrice()) + " ₫.");
            return;
        }

        String bidderId = UserSession.getInstance().getUserId();
        String bidderName = UserSession.getInstance().getFullName();
        if (bidderName == null || bidderName.isBlank()) bidderName = "Tôi";

        if (currentAuction != null) {
            if (bidderId == null || bidderId.isBlank()) {
                showMessage("Không xác định được tài khoản. Vui lòng đăng nhập lại.");
                return;
            }
            try {
                LocalDateTime previousEnd = currentAuction.getEndTime();
                BidUpdateEvent update = autoBidService.placeBidAndResolve(
                        currentAuction.getId(), bidderId, amount);
                userNameCache.put(bidderId, bidderName);
                refreshAuctionAfterAutoBids();
                showNewBids(update.getNewBids());
                hideMessage();
                bidField.clear();
                if (currentAuction != null && AntiSniping.wasExtended(previousEnd, currentAuction.getEndTime())) {
                    showMessage(AntiSniping.MESSAGE);
                }
            } catch (DataAccessException e) {
                showMessage(e.getMessage());
            } catch (RuntimeException e) {
                showMessage(e.getMessage());
            }
            return;
        }

        hideMessage();
        onNewBid(bidderName, amount, LocalDateTime.now());
        bidField.clear();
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

    private boolean isTargetReached() {
        return targetTime != null && !LocalDateTime.now().isBefore(targetTime);
    }

    private void endAuction() {
        if (currentAuction != null) {
            try {
                Auction fresh = auctionDao.findById(currentAuction.getId());
                if (fresh != null && fresh.getEndTime() != null
                        && fresh.getEndTime().isAfter(LocalDateTime.now())) {
                    currentAuction = fresh;
                    targetTime = fresh.getEndTime();
                    showMessage(AntiSniping.MESSAGE);
                    return;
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
            AuctionMapper.syncExpiredStatusIfNeeded(currentAuction, AuctionStatus.FINISHED);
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
        roomStatus = AuctionStatus.CANCELLED;
        clockLabel.setText("00:00:00");
        statusLabel.setText(AuctionStatus.CANCELLED.getLabel());
        setBidControlsDisabled(true);
        stopTimelines();
        if (currentItem != null) {
            currentItem.setStatus(AuctionStatus.CANCELLED);
        }
        if (currentAuction != null) {
            AuctionMapper.syncExpiredStatusIfNeeded(currentAuction, AuctionStatus.CANCELLED);
        } else if (currentItem != null) {
            AuctionMapper.updateStatusInDb(currentItem.getId(), AuctionStatus.CANCELLED);
        }
        updatePayButtonVisibility();
        showMessage("Quá 5 phút chưa thanh toán — phiên đã bị hủy.");
    }

    private void stopTimelines() {
        if (clockTimeline != null) clockTimeline.stop();
        if (syncTimeline != null)  syncTimeline.stop();
    }
}
