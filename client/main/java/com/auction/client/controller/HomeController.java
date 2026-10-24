package com.auction.client.controller;

import com.auction.client.model.AuctionItem;
import com.auction.client.model.AuctionStatus;
import com.auction.client.util.SceneNavigator;
import javafx.animation.KeyFrame;
import javafx.animation.ScaleTransition;
import javafx.animation.Timeline;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.Toggle;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.util.Duration;

import java.io.IOException;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

public class HomeController {
    @FXML private TextField searchField;
    @FXML private ComboBox<String> categoryCombo;
    @FXML private Label balanceLabel;
    @FXML private Circle liveDot;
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
    @FXML private Button homeNav;
    @FXML private Button joiningNav;
    @FXML private Button historyNav;
    @FXML private Button myProductsNav;
    @FXML private Button walletNav;

    private final List<AuctionItem> items = new ArrayList<>();
    private final List<AuctionCardController> cards = new ArrayList<>();
    private Timeline countdown;
    private String currentSection = "home";

    @FXML
    private void initialize() {
        balanceLabel.setText(formatVnd(11000000));
        categoryCombo.getItems().addAll("Tất cả danh mục", "Điện tử", "Nghệ thuật", "Xe cộ");
        categoryCombo.getSelectionModel().selectFirst();
        seedDemoItems();
        pulseLiveDot();
        bindFilters();
        startCountdown();
        showHome();
    }

    @FXML
    private void handleHome() {
        showHome();
    }

    @FXML
    private void handleJoining() {
        showPlaceholder(joiningNav, "Phiên đang tham gia", "Các phiên bạn đã trả giá sẽ xuất hiện tại đây.");
    }

    @FXML
    private void handleHistory() {
        showPlaceholder(historyNav, "Lịch sử đấu giá", "Theo dõi các phiên đã kết thúc và kết quả của bạn.");
    }

    @FXML
    private void handleMyProducts() {
        showPlaceholder(myProductsNav, "Sản phẩm của tôi", "Quản lý sản phẩm bạn đang đưa ra đấu giá.");
    }

    @FXML
    private void handleWallet() {
        showPlaceholder(walletNav, "Quản lý ví", "Nạp, rút và xem lịch sử giao dịch ví của bạn.");
    }

    @FXML
    private void handleProfile() {
        showPlaceholder(homeNav, "Hồ sơ cá nhân", "Thông tin tài khoản sẽ được bổ sung ở bước tiếp theo.");
    }

    @FXML
    private void handleLogout() throws IOException {
        stopCountdown();
        SceneNavigator.switchRoot(homeNav, "/com/auction/client/fxml/Login.fxml", "Auction System — Đăng nhập");
    }

    private void showHome() {
        currentSection = "home";
        setActiveNav(homeNav);
        applyFilters();
    }

    private void showPlaceholder(Button nav, String title, String subtitle) {
        currentSection = "placeholder";
        setActiveNav(nav);
        auctionFlow.getChildren().clear();
        auctionFlow.setVisible(false);
        auctionFlow.setManaged(false);
        emptyState.setVisible(true);
        emptyState.setManaged(true);
        emptyTitle.setText(title);
        emptySubtitle.setText(subtitle);
    }

    private void setActiveNav(Button selected) {
        List.of(homeNav, joiningNav, historyNav, myProductsNav, walletNav).forEach(button ->
                button.getStyleClass().remove("nav-item-active"));
        if (!selected.getStyleClass().contains("nav-item-active")) {
            selected.getStyleClass().add("nav-item-active");
        }
    }

    private void bindFilters() {
        searchField.textProperty().addListener((obs, oldVal, newVal) -> {
            if ("home".equals(currentSection)) {
                applyFilters();
            }
        });
        categoryCombo.valueProperty().addListener((obs, oldVal, newVal) -> {
            if ("home".equals(currentSection)) {
                applyFilters();
            }
        });
        statusFilterGroup.selectedToggleProperty().addListener((obs, oldToggle, selected) -> {
            if (selected == null && oldToggle != null) {
                oldToggle.setSelected(true);
                return;
            }
            if ("home".equals(currentSection)) {
                applyFilters();
            }
        });
    }

    private void applyFilters() {
        currentSection = "home";
        String keyword = searchField.getText() == null ? "" : searchField.getText().trim().toLowerCase(Locale.ROOT);
        String category = categoryCombo.getValue();
        List<AuctionItem> visible = items.stream()
                .filter(item -> keyword.isEmpty() || item.getName().toLowerCase(Locale.ROOT).contains(keyword))
                .filter(item -> category == null || "Tất cả danh mục".equals(category) || item.getCategory().equals(category))
                .filter(this::matchesStatusFilter)
                .toList();

        renderCards(visible);
    }

    private boolean matchesStatusFilter(AuctionItem item) {
        Toggle selected = statusFilterGroup.getSelectedToggle();
        if (selected == null || selected == filterAll) {
            return true;
        }
        AuctionStatus status = item.getStatus();
        if (selected == filterOpen) {
            return status == AuctionStatus.OPEN;
        }
        if (selected == filterRunning) {
            return status == AuctionStatus.RUNNING;
        }
        if (selected == filterFinished) {
            return status == AuctionStatus.FINISHED;
        }
        if (selected == filterSettled) {
            return status.isSettled();
        }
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
            emptyTitle.setText("Không có phiên phù hợp");
            emptySubtitle.setText("Thử đổi bộ lọc, danh mục hoặc từ khóa tìm kiếm.");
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


    private void seedDemoItems() {
        items.add(new AuctionItem(
                "demo-5d",
                "Phiên thử nghiệm 5 ngày",
                "Điện tử",
                1_000_000,
                0,
                5 * 24 * 3600L,
                AuctionStatus.RUNNING,
                Color.web("#245c78")));
    }

    private void startCountdown() {
        countdown = new Timeline(new KeyFrame(Duration.seconds(1), event -> {
            items.forEach(AuctionItem::tick);
            cards.forEach(AuctionCardController::refresh);
        }));
        countdown.setCycleCount(Timeline.INDEFINITE);
        countdown.play();
    }

    private void stopCountdown() {
        if (countdown != null) {
            countdown.stop();
        }
    }

    private void pulseLiveDot() {
        ScaleTransition pulse = new ScaleTransition(Duration.millis(900), liveDot);
        pulse.setFromX(1);
        pulse.setFromY(1);
        pulse.setToX(1.35);
        pulse.setToY(1.35);
        pulse.setAutoReverse(true);
        pulse.setCycleCount(ScaleTransition.INDEFINITE);
        pulse.play();
    }
    private static String formatVnd(double amount) {
        return NumberFormat.getInstance(Locale.of("vi", "VN")).format(amount) + " ₫";
    }
}
