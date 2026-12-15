package com.auction.client.controller;

import com.auction.client.model.AuctionItem;
import com.auction.client.model.AuctionStatus;
import com.auction.client.network.AuctionWebSocketClient;
import com.auction.client.util.AuctionMapper;
import com.auction.client.util.SceneNavigator;
import com.auction.client.util.UserSession;
import com.auction.common.protocol.EventType;
import com.auction.common.protocol.dto.AuctionDTO;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.Toggle;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.VBox;
import javafx.util.Duration;

import java.io.IOException;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

public class HomeController {
    @FXML private TextField searchField;
    @FXML private ComboBox<String> categoryCombo;
    @FXML private ToggleGroup statusFilterGroup;
    @FXML private ToggleButton filterAll;
    @FXML private ToggleButton filterOpen;
    @FXML private ToggleButton filterRunning;
    @FXML private ToggleButton filterFinished;
    @FXML private ToggleButton filterSettled;
    @FXML private FlowPane auctionFlow;
    @FXML private VBox emptyState;
    @FXML private Label emptyTitle;
    @FXML private Label emptySubtitle;
    @FXML private Label contentTitle;
    @FXML private Label contentSubtitle;
    @FXML private Button homeNav;
    @FXML private Button wonProductsNav;
    @FXML private Button myProductsNav;

    @FXML private Label  balanceLabel;
    @FXML private Label  userNameLabel;
    @FXML private Label  userRoleLabel;

    private final Map<String, AuctionItem> items = new LinkedHashMap<>();
    private final Set<String> deletedAuctionIds = new HashSet<>();
    private final List<AuctionCardController> cards = new ArrayList<>();
    private final Gson gson = new Gson();
    private Timeline countdown;
    private String currentSection = "home";

    @FXML
    private void initialize() {
        categoryCombo.getItems().addAll("Tất cả danh mục", "Điện tử", "Nghệ thuật", "Xe cộ");
        categoryCombo.getSelectionModel().selectFirst();
        bindFilters();
        auctionFlow.sceneProperty().addListener((obs, oldScene, newScene) -> {
            AuctionWebSocketClient client = AuctionWebSocketClient.getInstance();
            if (newScene == null) {
                client.setEventListener(null);
                stopCountdown();
            } else {
                client.setEventListener(this::handleServerEvent);
                items.clear();
                deletedAuctionIds.clear();
                loadItemsFromServer();
                startCountdown();
            }
        });
        showHome();

        UserSession session = UserSession.getInstance();
        String fullName = session.getFullName();
        String role     = session.getRole();
        setUserBlock(
                (fullName != null && !fullName.isBlank()) ? fullName : "Demo User",
                (role     != null && !role.isBlank())     ? role     : "BIDDER");
        balanceLabel.setText(formatVnd(0.0));
    }

    private void handleServerEvent(EventType event, JsonObject data) {
        if (event == EventType.AUCTION_CREATED) {
            AuctionDTO dto = gson.fromJson(data.get("auction"), AuctionDTO.class);
            if (deletedAuctionIds.contains(dto.id)) return;
            items.putIfAbsent(dto.id, AuctionMapper.fromDTO(dto));
            applyFilters();
        } else if (event == EventType.AUCTION_DELETED) {
            String id = data.get("auctionId").getAsString();
            deletedAuctionIds.add(id);
            if (items.remove(id) != null) applyFilters();
        }
    }

    private void loadItemsFromServer() {
        AuctionWebSocketClient.getInstance().listAuctions(null, null)
                .thenAccept(res -> Platform.runLater(() -> {
                    if (Boolean.TRUE.equals(res.ok) && res.payload != null) {
                        JsonObject data = res.payload.getAsJsonObject();
                        JsonArray arr = data.getAsJsonArray("auctions");
                        if (arr != null) {
                            for (JsonElement el : arr) {
                                AuctionDTO dto = gson.fromJson(el, AuctionDTO.class);
                                if (deletedAuctionIds.contains(dto.id)) continue;
                                items.put(dto.id, AuctionMapper.fromDTO(dto));
                            }
                        }
                        applyFilters();
                    }
                }))
                .exceptionally(ex -> {
                    System.err.println("[HomeController] Không thể tải dữ liệu từ Server: " + ex.getMessage());
                    return null;
                });
    }

    public void setUserBlock(String fullName, String role) {
        userNameLabel.setText(fullName != null ? fullName.trim() : "");
        userRoleLabel.setText(role != null ? role : "");
        String badgeStyle = switch (role != null ? role : "") {
            case "SELLER" -> "-fx-background-color:#1a2a3a; -fx-text-fill:#5ab4f5;";
            case "ADMIN"  -> "-fx-background-color:#2a1a1a; -fx-text-fill:#f56b5a;";
            default       -> "-fx-background-color:#1a3324; -fx-text-fill:#4fb572;";
        };
        userRoleLabel.setStyle(badgeStyle +
                "-fx-background-radius:999; -fx-font-size:10px;" +
                "-fx-font-weight:bold; -fx-padding:2 8;");
    }

    @FXML private void handleHome() { showHome(); }

    @FXML
    private void handleWonProducts() {
        if (UserSession.getInstance().isSeller()) {
            showWarning("Seller không thể vào.");
            return;
        }
        showWonProducts();
    }

    @FXML
    private void handleMyProducts() throws IOException {
        if (!UserSession.getInstance().isSeller()) {
            showWarning("Chỉ người bán (Seller) mới được vào.");
            return;
        }
        stopCountdown();
        SceneNavigator.goMyProducts(myProductsNav);
    }

    private void showWarning(String message) {
        Alert alert = new Alert(Alert.AlertType.WARNING);
        alert.setTitle("Thông báo");
        alert.setHeaderText(null);
        alert.setContentText(message);
        alert.showAndWait();
    }

    @FXML
    private void handleLogout() throws IOException {
        stopCountdown();
        UserSession.logout();
        SceneNavigator.switchRoot(homeNav, "/com/auction/client/fxml/Login.fxml", "Auction System — Đăng nhập");
    }

    private void showHome() {
        currentSection = "home";
        contentTitle.setText("Phiên đấu giá");
        contentSubtitle.setText("Xem thông tin phiên và vào phòng đấu giá khi sẵn sàng.");
        setActiveNav(homeNav);
        applyFilters();
    }

    private void showWonProducts() {
        currentSection = "won";
        contentTitle.setText("Sản phẩm đã thắng");
        contentSubtitle.setText("Các phiên đã kết thúc mà bạn là người dẫn đầu.");
        setActiveNav(wonProductsNav);
        applyFilters();
    }

    private void setActiveNav(Button selected) {
        List.of(homeNav, wonProductsNav, myProductsNav).forEach(b ->
                b.getStyleClass().remove("nav-item-active"));
        if (!selected.getStyleClass().contains("nav-item-active"))
            selected.getStyleClass().add("nav-item-active");
    }

    private void bindFilters() {
        searchField.textProperty().addListener((obs, o, n) -> {
            if (isFilterableSection()) applyFilters();
        });
        categoryCombo.valueProperty().addListener((obs, o, n) -> {
            if (isFilterableSection()) applyFilters();
        });
        statusFilterGroup.selectedToggleProperty().addListener((obs, oldToggle, selected) -> {
            if (selected == null && oldToggle != null) { oldToggle.setSelected(true); return; }
            if (isFilterableSection()) applyFilters();
        });
    }

    private boolean isFilterableSection() {
        return "home".equals(currentSection) || "won".equals(currentSection);
    }

    private void applyFilters() {
        boolean wonOnly = "won".equals(currentSection);
        String keyword  = searchField.getText() == null ? "" : searchField.getText().trim().toLowerCase(Locale.ROOT);
        String category = categoryCombo.getValue();
        List<AuctionItem> visible = items.values().stream()
                .filter(item -> !wonOnly || isWonProduct(item))
                .filter(item -> keyword.isEmpty() || item.getName().toLowerCase(Locale.ROOT).contains(keyword))
                .filter(item -> category == null || "Tất cả danh mục".equals(category) || item.getCategory().equals(category))
                .filter(this::matchesStatusFilter)
                .toList();
        renderCards(visible);
    }

    private static boolean isWonProduct(AuctionItem item) {
        AuctionStatus status = item.getStatus();
        boolean ended = status == AuctionStatus.FINISHED || status.isSettled();
        return ended && item.isCurrentUserLeader();
    }

    private boolean matchesStatusFilter(AuctionItem item) {
        Toggle selected = statusFilterGroup.getSelectedToggle();
        if (selected == null || selected == filterAll) return true;
        AuctionStatus status = item.getStatus();
        if (selected == filterOpen)     return status == AuctionStatus.OPEN;
        if (selected == filterRunning)  return status == AuctionStatus.RUNNING;
        if (selected == filterFinished) return status == AuctionStatus.FINISHED;
        if (selected == filterSettled)  return status.isSettled();
        return true;
    }

    private void renderCards(List<AuctionItem> visible) {
        auctionFlow.getChildren().clear();
        cards.clear();

        if (visible.isEmpty()) {
            auctionFlow.setVisible(false);
            auctionFlow.setManaged(false);
            emptyState.setVisible(true);
            emptyState.setManaged(true);
            if ("won".equals(currentSection)) {
                emptyTitle.setText("Chưa có sản phẩm phù hợp");
                emptySubtitle.setText("Các phiên đã kết thúc mà bạn là người dẫn đầu sẽ xuất hiện tại đây.");
            } else {
                emptyTitle.setText("Không có phiên phù hợp");
                emptySubtitle.setText("Thử đổi bộ lọc, danh mục hoặc từ khóa tìm kiếm.");
            }
            return;
        }

        emptyState.setVisible(false);
        emptyState.setManaged(false);
        auctionFlow.setVisible(true);
        auctionFlow.setManaged(true);

        for (AuctionItem item : visible) {
            try {
                FXMLLoader loader = new FXMLLoader(Objects.requireNonNull(
                        getClass().getResource("/com/auction/client/fxml/AuctionCard.fxml")));
                auctionFlow.getChildren().add(loader.load());
                AuctionCardController controller = loader.getController();
                controller.setItem(item);
                cards.add(controller);
            } catch (IOException e) {
                throw new IllegalStateException("Không thể tải thẻ sản phẩm đấu giá.", e);
            }
        }
    }

    private void startCountdown() {
        countdown = new Timeline(new KeyFrame(Duration.seconds(1), event -> {
            boolean statusChanged = false;
            for (AuctionItem item : items.values()) {
                AuctionStatus previous = item.getStatus();
                item.tick();
                statusChanged |= previous != item.getStatus();
            }
            if (statusChanged && isFilterableSection()) {
                applyFilters();
            } else {
                cards.forEach(AuctionCardController::refresh);
            }
        }));
        countdown.setCycleCount(Timeline.INDEFINITE);
        countdown.play();
    }

    private void stopCountdown() {
        if (countdown != null) countdown.stop();
    }

    private static String formatVnd(double amount) {
        return NumberFormat.getInstance(Locale.of("vi", "VN")).format(amount) + " ₫";
    }
}
