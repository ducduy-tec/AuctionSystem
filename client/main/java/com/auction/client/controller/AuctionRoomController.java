package com.auction.client.controller;

import com.auction.client.model.AuctionItem;
import com.auction.client.model.AuctionStatus;
import com.auction.client.network.AuctionWebSocketClient;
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
import javafx.scene.chart.LineChart;
import javafx.scene.chart.XYChart;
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
    private final Gson gson = new Gson();

    private AuctionItem currentItem;
    private AuctionDTO currentAuctionDto;
    private AuctionStatus roomStatus = AuctionStatus.OPEN;
    private LocalDateTime targetTime;
    private AutoBid currentAutoBid;
    private long currentPrice = 0;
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
        priceSeries.getData().clear();

        loadAuctionState(item);
        loadAutoBidSettings();
        loadBidHistory(item.getId());
        applyFallbackItem(item);
        applyRoomState();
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

        client.subscribe(auctionId);
        client.getAuction(auctionId)
                .thenAccept(res -> Platform.runLater(() -> {
                    if (Boolean.TRUE.equals(res.ok) && res.payload != null) {
                        JsonObject data = res.payload.getAsJsonObject();
                        if (data.has("auction") && !data.get("auction").isJsonNull()) {
                            currentAuctionDto = gson.fromJson(data.get("auction"), AuctionDTO.class);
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
                        priceSeries.getData().clear();
                        JsonArray bids = data.getAsJsonArray("recentBids");
                        if (bids != null) {
                            for (JsonElement el : bids) {
                                BidDTO b = gson.fromJson(el, BidDTO.class);
                                appendBidToView(b.bidderName, b.amount, toLocalDateTime(b.timestamp));
                            }
                        }

                        stopTimelines();
                        applyRoomState();
                    } else if (res.error != null) {
                        showMessage(res.error.message);
                    }
                }))
                .exceptionally(ex -> {
                    Platform.runLater(() -> showMessage("Không thể tải phiên từ server: " + ex.getMessage()));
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

            LocalDateTime bidTime = LocalDateTime.now();
            if (data.has("bid") && data.get("bid").isJsonObject()) {
                BidDTO bidDto = gson.fromJson(data.get("bid"), BidDTO.class);
                if (bidDto.timestamp > 0) {
                    bidTime = toLocalDateTime(bidDto.timestamp);
                }
            }

            if (data.has("endTime") && !data.get("endTime").isJsonNull()) {
                long newEndMillis = data.get("endTime").getAsLong();
                if (newEndMillis > 0 && currentAuctionDto != null && newEndMillis > currentAuctionDto.endTime) {
                    currentAuctionDto.endTime = newEndMillis;
                    targetTime = toLocalDateTime(newEndMillis);
                    showMessage("Phiên được gia hạn thêm 30 giây!");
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
            appendBidToView(leaderName, newPrice, bidTime);
            updatePayButtonVisibility();
        } else if (event == EventType.AUCTION_ENDED) {
            endAuction();
        } else if (event == EventType.AUCTION_STATUS_CHANGED) {
            String statusStr = data.has("status") ? data.get("status").getAsString() : "";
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
        String auctionId = currentItem != null ? currentItem.getId() : null;
        if (!AuctionMapper.updateStatusInDb(auctionId, AuctionStatus.PAID)) {
            showMessage("Không thể cập nhật thanh toán.");
            return;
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
        }
    }

    private void stopTimelines() {
        if (clockTimeline != null) clockTimeline.stop();
    }
}
