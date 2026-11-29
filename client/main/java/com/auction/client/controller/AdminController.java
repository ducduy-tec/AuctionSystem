package com.auction.client.controller;

import com.auction.client.model.AuctionItem;
import com.auction.client.model.AuctionStatus;
import com.auction.client.util.AuctionMapper;
import com.auction.client.util.SceneNavigator;
import com.auction.client.util.UserSession;
import com.auction.common.exception.DataAccessException;
import com.auction.common.model.Auction;
import com.auction.common.model.item.Item;
import com.auction.server.dao.impl.AuctionDaoImpl;
import com.auction.server.dao.impl.BidDaoImpl;
import com.auction.server.dao.impl.ItemDaoImpl;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.*;

import java.io.IOException;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

public class AdminController {

    private static final NumberFormat VND = NumberFormat.getInstance(Locale.of("vi", "VN"));

    @FXML private Label         adminNameLabel;
    @FXML private Label         totalLabel;
    @FXML private VBox          auctionRows;
    @FXML private StackPane     emptyPane;
    @FXML private ToggleButton  chipAll;
    @FXML private ToggleButton  chipOpen;
    @FXML private ToggleButton  chipRunning;
    @FXML private ToggleButton  chipFinished;
    @FXML private ToggleButton  chipCancelled;

    private final List<AuctionItem> allItems = new ArrayList<>();
    private String activeFilter = "ALL";
    private final List<Auction> allAuctions = new ArrayList<>();

    @FXML
    private void initialize() {
        String name = UserSession.getInstance().getUsername();
        adminNameLabel.setText(name != null && !name.isBlank() ? name : "Admin");
        loadFromDb();
        renderRows();
    }

    private void loadFromDb() {
        try {
            AuctionDaoImpl auctionDao = new AuctionDaoImpl();
            ItemDaoImpl    itemDao    = new ItemDaoImpl();
            BidDaoImpl     bidDao     = new BidDaoImpl();

            List<Auction> auctions = auctionDao.findAll();
            for (Auction auction : auctions) {
                Item item = itemDao.findById(auction.getItemId());
                if (item == null) continue;
                int bidCount = bidDao.findByAuctionId(auction.getId()).size();
                AuctionItem ai = AuctionMapper.toAuctionItem(auction, item, bidCount, null);
                AuctionMapper.syncExpiredStatusIfNeeded(auction, ai.getStatus());
                allItems.add(ai);
                allAuctions.add(auction);
            }
        } catch (DataAccessException e) {
            System.err.println("[AdminController] Lỗi tải dữ liệu: " + e.getMessage());
        }
    }

    @FXML private void handleNavAuctions() {}

    @FXML private void handleLogout() throws IOException {
        UserSession.logout();
        SceneNavigator.switchRoot(adminNameLabel, "/com/auction/client/fxml/Login.fxml", "Auction System — Đăng nhập");
    }

    @FXML private void handleFilter() {
        for (ToggleButton chip : List.of(chipAll, chipOpen, chipRunning, chipFinished, chipCancelled)) {
            if (chip.isSelected()) {
                activeFilter = chip.getText().toUpperCase();
                List.of(chipAll, chipOpen, chipRunning, chipFinished, chipCancelled)
                        .stream().filter(c -> c != chip).forEach(c -> c.setSelected(false));
                renderRows();
                return;
            }
        }
        chipAll.setSelected(true);
        activeFilter = "ALL";
        renderRows();
    }

    private void renderRows() {
        auctionRows.getChildren().clear();

        List<AuctionItem> filtered = allItems.stream()
                .filter(this::matchFilter)
                .toList();

        totalLabel.setText(filtered.size() + " / " + allItems.size() + " phiên");

        boolean empty = filtered.isEmpty();
        emptyPane.setVisible(empty);
        emptyPane.setManaged(empty);

        for (AuctionItem item : filtered) {
            auctionRows.getChildren().add(buildRow(item));
        }
    }

    private boolean matchFilter(AuctionItem item) {
        return switch (activeFilter) {
            case "OPEN"      -> item.getStatus() == AuctionStatus.OPEN;
            case "RUNNING"   -> item.getStatus() == AuctionStatus.RUNNING;
            case "FINISHED"  -> item.getStatus() == AuctionStatus.FINISHED;
            case "CANCELLED" -> item.getStatus() == AuctionStatus.CANCELLED;
            default          -> true;
        };
    }

    private HBox buildRow(AuctionItem item) {
        HBox row = new HBox(0);
        row.getStyleClass().add("admin-row");
        row.setAlignment(Pos.CENTER_LEFT);

        VBox nameCol = new VBox(2);
        nameCol.setMinWidth(260);
        HBox.setHgrow(nameCol, Priority.ALWAYS);
        Label nameLbl = new Label(item.getName());
        nameLbl.getStyleClass().add("row-name");
        Label idLbl = new Label("ID: " + item.getId());
        idLbl.getStyleClass().add("row-sub");
        nameCol.getChildren().addAll(nameLbl, idLbl);

        Label catLbl = new Label(item.getCategory());
        catLbl.getStyleClass().add("row-sub");
        catLbl.setMinWidth(110);

        Label priceLbl = new Label(VND.format(item.getCurrentHighestBid()) + " ₫");
        priceLbl.getStyleClass().add("row-price");
        priceLbl.setMinWidth(130);

        Label bidsLbl = new Label(String.valueOf(item.getBidCount()));
        bidsLbl.getStyleClass().add("row-bids");
        bidsLbl.setMinWidth(80);

        Label statusPill = statusPill(item.getStatus());
        statusPill.setMinWidth(100);

        HBox actions = new HBox(8);
        actions.setAlignment(Pos.CENTER_LEFT);
        actions.setMinWidth(230);

        Button detailBtn = new Button("Chi tiết");
        detailBtn.getStyleClass().add("btn-detail");
        detailBtn.setOnAction(e -> handleDetail(item));

        Button cancelBtn = new Button("Hủy phiên");
        cancelBtn.getStyleClass().add("btn-cancel");
        boolean canCancel = item.getStatus() == AuctionStatus.OPEN
                         || item.getStatus() == AuctionStatus.RUNNING;
        cancelBtn.setDisable(!canCancel);
        cancelBtn.setOnAction(e -> handleCancel(item));

        Button deleteBtn = new Button("Xóa");
        deleteBtn.getStyleClass().add("btn-delete");
        deleteBtn.setOnAction(e -> handleDelete(item));

        actions.getChildren().addAll(detailBtn, cancelBtn, deleteBtn);
        row.getChildren().addAll(nameCol, catLbl, priceLbl, bidsLbl, statusPill, actions);
        return row;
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

    private void handleDetail(AuctionItem item) {
        try {
            AuctionDetailController detail = SceneNavigator.open(
                    adminNameLabel,
                    "/com/auction/client/fxml/AuctionDetail.fxml",
                    "Auction System — " + item.getName());
            detail.show(item);
        } catch (IOException ex) {
            showError("Không thể mở chi tiết phiên: " + ex.getMessage());
        }
    }

    private void handleCancel(AuctionItem item) {
        boolean confirmed = confirm(
                "Hủy phiên đấu giá",
                "Bạn có chắc chắn muốn hủy phiên \"" + item.getName() + "\" không?\n"
                        + "Hành động này không thể hoàn tác.");
        if (!confirmed) return;

        try {
            AuctionDaoImpl dao = new AuctionDaoImpl();
            Auction auction = allAuctions.stream()
                    .filter(a -> a.getId().equals(item.getId()))
                    .findFirst().orElse(null);
            if (auction != null) {
                auction.setStatus(com.auction.common.model.AuctionStatus.CANCELED);
                dao.update(auction);
            }
        } catch (DataAccessException e) {
            showError("Không thể hủy phiên trong DB: " + e.getMessage());
            return;
        }

        item.setStatus(AuctionStatus.CANCELLED);
        renderRows();
    }

    private void handleDelete(AuctionItem item) {
        boolean confirmed = confirm(
                "Xóa sản phẩm",
                "Bạn có chắc chắn muốn xóa \"" + item.getName() + "\" không?\n"
                        + "Phiên đấu giá liên quan cũng sẽ bị xóa.");
        if (!confirmed) return;

        try {
            AuctionDaoImpl auctionDao = new AuctionDaoImpl();
            ItemDaoImpl    itemDao    = new ItemDaoImpl();
            Auction auction = allAuctions.stream()
                    .filter(a -> a.getId().equals(item.getId()))
                    .findFirst().orElse(null);
            if (auction != null) {
                try { auctionDao.delete(auction.getId()); } catch (DataAccessException ignored) {}
                try { itemDao.delete(auction.getItemId()); } catch (DataAccessException ignored) {}
                allAuctions.remove(auction);
            }
        } catch (Exception e) {
            showError("Lỗi khi xóa: " + e.getMessage());
            return;
        }

        allItems.remove(item);
        renderRows();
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

    public void cancelItem(String id) {
        allItems.stream().filter(i -> i.getId().equals(id)).findFirst()
                .ifPresent(i -> { i.setStatus(AuctionStatus.CANCELLED); renderRows(); });
    }
}
