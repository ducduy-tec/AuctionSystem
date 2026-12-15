package com.auction.client.controller;

import com.auction.client.model.AuctionItem;
import com.auction.client.model.AuctionStatus;
import com.auction.client.network.AuctionWebSocketClient;
import com.auction.client.util.AuctionMapper;
import com.auction.client.util.SceneNavigator;
import com.auction.client.util.UserSession;
import com.auction.common.protocol.dto.AuctionDTO;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Label;
import javafx.scene.control.RadioButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

import java.io.IOException;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

public class AdminController {

    private static final NumberFormat VND = NumberFormat.getInstance(Locale.of("vi", "VN"));

    @FXML private Label         adminNameLabel;
    @FXML private Label         totalLabel;
    @FXML private VBox          auctionRows;
    @FXML private HBox          tableHeader;
    @FXML private StackPane     emptyPane;
    @FXML private FlowPane      statusFilters;

    private final Gson gson = new Gson();
    private final List<AuctionItem> allItems = new ArrayList<>();
    private final ToggleGroup filterGroup = new ToggleGroup();
    private AuctionStatus activeFilter;

    @FXML
    private void initialize() {
        String name = UserSession.getInstance().getUsername();
        adminNameLabel.setText(name != null && !name.isBlank() ? name : "Admin");
        tableHeader.prefWidthProperty().bind(auctionRows.widthProperty());
        addStatusFilter("Tất cả", null).setSelected(true);
        for (AuctionStatus status : AuctionStatus.values()) {
            addStatusFilter(status.getLabel(), status);
        }
        loadFromServer();
    }

    private void loadFromServer() {
        AuctionWebSocketClient.getInstance().listAuctions(null, null)
                .thenAccept(res -> Platform.runLater(() -> {
                    if (Boolean.TRUE.equals(res.ok) && res.payload != null) {
                        allItems.clear();
                        JsonObject data = res.payload.getAsJsonObject();
                        JsonArray arr = data.getAsJsonArray("auctions");
                        if (arr != null) {
                            for (JsonElement el : arr) {
                                AuctionDTO dto = gson.fromJson(el, AuctionDTO.class);
                                allItems.add(AuctionMapper.fromDTO(dto));
                            }
                        }
                        renderRows();
                    }
                }))
                .exceptionally(ex -> {
                    System.err.println("[AdminController] Lỗi tải dữ liệu từ Server: " + ex.getMessage());
                    return null;
                });
    }

    @FXML private void handleNavAuctions() {}

    @FXML private void handleLogout() throws IOException {
        UserSession.logout();
        SceneNavigator.switchRoot(adminNameLabel, "/com/auction/client/fxml/Login.fxml", "Auction System — Đăng nhập");
    }

    private RadioButton addStatusFilter(String label, AuctionStatus status) {
        RadioButton button = new RadioButton(label);
        button.getStyleClass().setAll("toggle-button", "admin-chip");
        button.setToggleGroup(filterGroup);
        button.selectedProperty().addListener((observable, wasSelected, selected) -> {
            if (selected) {
                activeFilter = status;
                renderRows();
            }
        });
        statusFilters.getChildren().add(button);
        return button;
    }

    private void renderRows() {
        auctionRows.getChildren().clear();

        List<AuctionItem> filtered = allItems.stream()
                .filter(item -> activeFilter == null || item.getStatus() == activeFilter)
                .toList();

        totalLabel.setText(filtered.size() + " / " + allItems.size() + " phiên");

        boolean empty = filtered.isEmpty();
        emptyPane.setVisible(empty);
        emptyPane.setManaged(empty);

        for (AuctionItem item : filtered) {
            auctionRows.getChildren().add(buildRow(item));
        }
    }

    private HBox buildRow(AuctionItem item) {
        HBox row = new HBox(0);
        row.getStyleClass().add("admin-row");
        row.setAlignment(Pos.CENTER_LEFT);

        VBox nameCol = new VBox(2);
        nameCol.setMinWidth(0);
        nameCol.setPrefWidth(260);
        nameCol.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(nameCol, Priority.ALWAYS);
        Label nameLbl = new Label(item.getName());
        nameLbl.getStyleClass().add("row-name");
        Label idLbl = new Label("ID: " + item.getId());
        idLbl.getStyleClass().add("row-sub");
        nameCol.getChildren().addAll(nameLbl, idLbl);

        Label catLbl = new Label(item.getCategory());
        catLbl.getStyleClass().add("row-sub");
        fixWidth(catLbl, 110);

        Label priceLbl = new Label(VND.format(item.getCurrentHighestBid()) + " ₫");
        priceLbl.getStyleClass().add("row-price");
        fixWidth(priceLbl, 130);

        Label bidsLbl = new Label(String.valueOf(item.getBidCount()));
        bidsLbl.getStyleClass().add("row-bids");
        fixWidth(bidsLbl, 80);

        Label statusPill = statusPill(item.getStatus());
        HBox statusCell = new HBox(statusPill);
        statusCell.setAlignment(Pos.CENTER_LEFT);
        fixWidth(statusCell, 100);

        HBox actions = new HBox(8);
        actions.setAlignment(Pos.CENTER_LEFT);
        fixWidth(actions, 160);

        Button cancelBtn = new Button("Hủy phiên");
        cancelBtn.getStyleClass().add("btn-cancel");
        boolean canCancel = item.getStatus() == AuctionStatus.OPEN
                         || item.getStatus() == AuctionStatus.RUNNING;
        cancelBtn.setDisable(!canCancel);
        cancelBtn.setOnAction(e -> handleCancel(item));

        Button deleteBtn = new Button("Xóa");
        deleteBtn.getStyleClass().add("btn-delete");
        deleteBtn.setOnAction(e -> handleDelete(item));

        actions.getChildren().addAll(cancelBtn, deleteBtn);
        row.getChildren().addAll(nameCol, catLbl, priceLbl, bidsLbl, statusCell, actions);
        return row;
    }
    private static void fixWidth(Region node, double width) {
        node.setMinWidth(width);
        node.setPrefWidth(width);
        node.setMaxWidth(width);
    }

    private static Label statusPill(AuctionStatus status) {
        Label pill = new Label(status.getLabel());
        String styleClass = switch (status) {
            case OPEN      -> "pill-open";
            case RUNNING   -> "pill-running";
            case FINISHED  -> "pill-finished";
            case CANCELLED -> "pill-cancelled";
            case PAID      -> "pill-paid";
        };
        pill.getStyleClass().add(styleClass);
        return pill;
    }

    private void handleCancel(AuctionItem item) {
        boolean confirmed = confirm(
                "Hủy phiên đấu giá",
                "Bạn có chắc chắn muốn hủy phiên \"" + item.getName() + "\" không?\n"
                        + "Hành động này không thể hoàn tác.");
        if (!confirmed) return;

        AuctionWebSocketClient.getInstance().cancelAuction(item.getId())
                .thenAccept(res -> Platform.runLater(() -> {
                    if (Boolean.TRUE.equals(res.ok)) {
                        item.setStatus(AuctionStatus.CANCELLED);
                        renderRows();
                    } else {
                        String err = (res.error != null && res.error.message != null)
                                ? res.error.message : "Không thể hủy phiên.";
                        showError(err);
                    }
                }))
                .exceptionally(ex -> {
                    Platform.runLater(() -> showError("Lỗi kết nối server: " + ex.getMessage()));
                    return null;
                });
    }

    private void handleDelete(AuctionItem item) {
        boolean confirmed = confirm(
            "Xóa phiên đấu giá",
            "Xóa vĩnh viễn \"" + item.getName() + "\" cùng toàn bộ lịch sử đặt giá?\n"
                    + "Hành động này không thể hoàn tác.");
        if (!confirmed) return;

        AuctionWebSocketClient.getInstance().deleteAuction(item.getId())
            .thenAccept(res -> Platform.runLater(() -> {
                if (Boolean.TRUE.equals(res.ok)) {
                    allItems.remove(item);
                    renderRows();
                } else {
                    showError(res.error != null && res.error.message != null
                            ? res.error.message : "Không thể xóa phiên.");
                }
            }))
            .exceptionally(ex -> {
                Platform.runLater(() -> showError("Lỗi kết nối server: " + ex.getMessage()));
                return null;
            });
    }

    private static boolean confirm(String title, String message) {
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
        alert.setTitle(title);
        alert.setHeaderText(null);
        alert.setContentText(message);
        Optional<ButtonType> result = alert.showAndWait();
        return result.isPresent() && result.get() == ButtonType.OK;
    }

    private static void showError(String message) {
        Alert alert = new Alert(Alert.AlertType.ERROR);
        alert.setTitle("Lỗi");
        alert.setHeaderText(null);
        alert.setContentText(message);
        alert.showAndWait();
    }
}
