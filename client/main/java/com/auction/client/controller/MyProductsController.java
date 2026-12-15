package com.auction.client.controller;

import com.auction.client.model.AuctionItem;
import com.auction.client.network.AuctionWebSocketClient;
import com.auction.client.util.AuctionMapper;
import com.auction.client.util.SceneNavigator;
import com.auction.client.util.UserSession;
import com.auction.common.protocol.dto.AuctionDTO;
import com.auction.common.protocol.dto.ItemDTO;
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
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.io.IOException;
import java.text.NumberFormat;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class MyProductsController {
    private static final String TYPE_ELECTRONICS = "Điện tử";
    private static final String TYPE_ART = "Nghệ thuật";
    private static final String TYPE_VEHICLE = "Xe cộ";

    @FXML private ComboBox<String> itemTypeCombo;
    @FXML private TextField itemTitleField;
    @FXML private TextField itemPriceField;
    @FXML private TextArea itemDescriptionField;
    @FXML private DatePicker startDatePicker;
    @FXML private TextField startTimeField;
    @FXML private TextField durationMinutesField;
    @FXML private VBox electronicsFields;
    @FXML private TextField brandField;
    @FXML private TextField electronicsModelField;
    @FXML private TextField warrantyField;
    @FXML private VBox artFields;
    @FXML private TextField artistField;
    @FXML private TextField yearCreatedField;
    @FXML private TextField mediumField;
    @FXML private VBox vehicleFields;
    @FXML private TextField makeField;
    @FXML private TextField vehicleModelField;
    @FXML private TextField manufacturingYearField;
    @FXML private TextField mileageField;
    @FXML private Label createItemMessage;
    @FXML private VBox myProductsList;
    @FXML private Button homeNav;

    private final Gson gson = new Gson();
    private final List<AuctionDTO> myAuctionDtos = new ArrayList<>();

    @FXML
    private void initialize() {
        itemTypeCombo.getItems().addAll(TYPE_ELECTRONICS, TYPE_ART, TYPE_VEHICLE);
        itemTypeCombo.valueProperty().addListener((obs, oldVal, newVal) -> updateTypeFields(newVal));
        updateTypeFields(null);
        loadFromServer();
    }

    @FXML private void handleHome()        throws IOException { SceneNavigator.goHome(homeNav); }
    @FXML private void handleMyProducts()  {}
    @FXML private void handleWonProducts() throws IOException {
        if (UserSession.getInstance().isSeller()) {
            javafx.scene.control.Alert alert = new javafx.scene.control.Alert(javafx.scene.control.Alert.AlertType.WARNING);
            alert.setTitle("Thông báo");
            alert.setHeaderText(null);
            alert.setContentText("Người bán (Seller) không thể vào.");
            alert.showAndWait();
            return;
        }
        SceneNavigator.goHome(homeNav);
    }

    @FXML
    private void handleLogout() throws IOException {
        UserSession.logout();
        SceneNavigator.switchRoot(homeNav, "/com/auction/client/fxml/Login.fxml", "Auction System — Đăng nhập");
    }

    @FXML
    private void handleCreateItem() {
        String type        = itemTypeCombo.getValue();
        String title       = text(itemTitleField);
        String description = itemDescriptionField.getText() == null ? "" : itemDescriptionField.getText().trim();
        String priceText   = text(itemPriceField);

        if (type == null || type.isBlank()) {
            showCreateMessage("Vui lòng chọn loại sản phẩm.", false); return;
        }
        if (title.isEmpty() || priceText.isEmpty()) {
            showCreateMessage("Vui lòng nhập tên sản phẩm và giá khởi điểm.", false); return;
        }

        long price;
        try {
            price = (long) Double.parseDouble(priceText.replace(".", "").replace(",", ""));
        } catch (NumberFormatException e) {
            showCreateMessage("Giá khởi điểm không hợp lệ.", false); return;
        }
        if (price <= 0) {
            showCreateMessage("Giá khởi điểm phải lớn hơn 0.", false); return;
        }

        LocalDateTime startTime;
        LocalDateTime endTime;
        try {
            startTime = parseStartTime();
            endTime   = startTime.plus(parseDuration());
        } catch (IllegalArgumentException e) {
            showCreateMessage(e.getMessage(), false); return;
        }

        String extraInfo;
        try {
            extraInfo = buildExtraSummary(type);
        } catch (IllegalArgumentException e) {
            showCreateMessage(e.getMessage(), false); return;
        }

        String fullDescription = description.isEmpty() ? extraInfo : description + " (" + extraInfo + ")";
        String apiType = mapTypeToApi(type);
        long startMillis = startTime.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        long endMillis = endTime.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        long defaultStep = Math.max(10_000L, price / 20);

        AuctionWebSocketClient client = AuctionWebSocketClient.getInstance();
        client.createItem(apiType, title, fullDescription, price)
                .thenCompose(itemRes -> {
                    if (!Boolean.TRUE.equals(itemRes.ok) || itemRes.payload == null) {
                        String err = (itemRes.error != null && itemRes.error.message != null)
                                ? itemRes.error.message : "Tạo sản phẩm thất bại.";
                        throw new RuntimeException(err);
                    }
                    JsonObject itemData = itemRes.payload.getAsJsonObject();
                    ItemDTO createdItem = gson.fromJson(itemData.get("item"), ItemDTO.class);
                    return client.createAuction(createdItem.id, defaultStep, startMillis, endMillis);
                })
                .thenAccept(aucRes -> Platform.runLater(() -> {
                    if (Boolean.TRUE.equals(aucRes.ok)) {
                        clearCreateForm();
                        showCreateMessage("Đã tạo sản phẩm \"" + title + "\" và mở phiên đấu giá.", true);
                        loadFromServer();
                    } else {
                        String err = (aucRes.error != null && aucRes.error.message != null)
                                ? aucRes.error.message : "Mở phiên đấu giá thất bại.";
                        showCreateMessage(err, false);
                    }
                }))
                .exceptionally(ex -> {
                    Platform.runLater(() -> {
                        Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                        showCreateMessage(cause.getMessage(), false);
                    });
                    return null;
                });
    }

    private void loadFromServer() {
        String sellerId = UserSession.getInstance().getUserId();
        if (sellerId == null || sellerId.isBlank()) {
            renderMyProducts();
            return;
        }

        AuctionWebSocketClient.getInstance().listAuctions(null, null)
                .thenAccept(res -> Platform.runLater(() -> {
                    if (Boolean.TRUE.equals(res.ok) && res.payload != null) {
                        myAuctionDtos.clear();
                        JsonObject data = res.payload.getAsJsonObject();
                        JsonArray arr = data.getAsJsonArray("auctions");
                        if (arr != null) {
                            for (JsonElement el : arr) {
                                AuctionDTO dto = gson.fromJson(el, AuctionDTO.class);
                                if (dto.item != null && sellerId.equals(dto.item.sellerId)) {
                                    myAuctionDtos.add(dto);
                                }
                            }
                        }
                        renderMyProducts();
                    }
                }))
                .exceptionally(ex -> {
                    System.err.println("[MyProductsController] Không thể tải sản phẩm: " + ex.getMessage());
                    return null;
                });
    }

    private void renderMyProducts() {
        myProductsList.getChildren().clear();
        if (myAuctionDtos.isEmpty()) {
            Label empty = new Label("Chưa có sản phẩm nào. Tạo sản phẩm ở form phía trên.");
            empty.getStyleClass().add("product-row-meta");
            myProductsList.getChildren().add(empty);
            return;
        }

        DateTimeFormatter clock = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
        for (AuctionDTO dto : myAuctionDtos) {
            ItemDTO item = dto.item;
            AuctionItem mapped = AuctionMapper.fromDTO(dto);

            VBox row = new VBox(4);
            row.setMinWidth(0);
            HBox.setHgrow(row, Priority.ALWAYS);

            Label name = new Label(item != null && item.name != null ? item.name : "Sản phẩm #" + dto.id);
            name.getStyleClass().add("product-row-title");

            String desc = (item != null && item.description != null && !item.description.isBlank())
                    ? "  ·  " + item.description : "";
            long startPrice = item != null ? item.startingPrice : dto.currentPrice;

            Label meta = new Label(mapped.getCategory() + "  ·  " + formatVnd(startPrice) + desc);
            meta.getStyleClass().add("product-row-meta");
            meta.setWrapText(true);

            row.getChildren().add(name);
            row.getChildren().add(meta);

            if (dto.startTime > 0 && dto.endTime > 0) {
                LocalDateTime st = Instant.ofEpochMilli(dto.startTime).atZone(ZoneId.systemDefault()).toLocalDateTime();
                LocalDateTime et = Instant.ofEpochMilli(dto.endTime).atZone(ZoneId.systemDefault()).toLocalDateTime();
                Label schedule = new Label("Bắt đầu " + st.format(clock)
                        + "  ·  Kết thúc " + et.format(clock)
                        + "  ·  " + formatSpan(Duration.between(st, et))
                        + "  ·  " + mapped.getStatus().getLabel());
                schedule.getStyleClass().add("product-row-meta");
                schedule.setWrapText(true);
                row.getChildren().add(schedule);
            }

            Button delete = new Button("Xóa");
            delete.getStyleClass().add("btn-delete");
            delete.setMinWidth(Button.USE_PREF_SIZE);
            delete.setDisable("PAID".equals(dto.status) || "RUNNING".equals(dto.status));
            delete.setOnAction(event -> deleteProduct(dto, delete));
            HBox entry = new HBox(12, row, delete);
            entry.setAlignment(Pos.CENTER_LEFT);
            entry.getStyleClass().add("product-row");
            myProductsList.getChildren().add(entry);
        }
    }

    private void deleteProduct(AuctionDTO dto, Button delete) {
        Alert confirm = new Alert(Alert.AlertType.CONFIRMATION,
                "Xóa sản phẩm “" + dto.item.name + "”?", ButtonType.CANCEL, ButtonType.OK);
        confirm.setHeaderText(null);
        if (confirm.showAndWait().orElse(ButtonType.CANCEL) != ButtonType.OK) return;

        delete.setDisable(true);
        AuctionWebSocketClient.getInstance().deleteAuction(dto.id)
                .whenComplete((res, error) -> Platform.runLater(() -> {
                    if (error == null && Boolean.TRUE.equals(res.ok)) {
                        myAuctionDtos.removeIf(auction -> dto.id.equals(auction.id));
                        renderMyProducts();
                        return;
                    }
                    delete.setDisable(false);
                    loadFromServer();
                    String message = error == null && res.error != null ? res.error.message
                            : "Xóa sản phẩm thất bại. Vui lòng thử lại.";
                    new Alert(Alert.AlertType.ERROR, message).show();
                }));
    }

    private void updateTypeFields(String type) {
        setVisible(electronicsFields, TYPE_ELECTRONICS.equals(type));
        setVisible(artFields,         TYPE_ART.equals(type));
        setVisible(vehicleFields,     TYPE_VEHICLE.equals(type));
        hideCreateMessage();
    }

    private static String mapTypeToApi(String type) {
        return switch (type) {
            case TYPE_ELECTRONICS -> "ELECTRONICS";
            case TYPE_ART         -> "ART";
            case TYPE_VEHICLE     -> "VEHICLE";
            default               -> "ELECTRONICS";
        };
    }

    private String buildExtraSummary(String type) {
        return switch (type) {
            case TYPE_ELECTRONICS -> required(brandField, "thương hiệu") + " "
                    + required(electronicsModelField, "model") + " · BH "
                    + parseInt(warrantyField, "số tháng bảo hành") + " tháng";
            case TYPE_ART -> required(artistField, "nghệ sĩ") + " · "
                    + parseInt(yearCreatedField, "năm sáng tác") + " · "
                    + required(mediumField, "chất liệu");
            case TYPE_VEHICLE -> required(makeField, "hãng xe") + " "
                    + required(vehicleModelField, "dòng xe") + " · "
                    + parseInt(manufacturingYearField, "năm sản xuất") + " · "
                    + parseDouble(mileageField, "số km") + " km";
            default -> throw new IllegalArgumentException("Loại sản phẩm không hỗ trợ.");
        };
    }

    private void clearCreateForm() {
        itemTitleField.clear();
        itemPriceField.clear();
        itemDescriptionField.clear();
        startDatePicker.setValue(null);
        startTimeField.clear();
        durationMinutesField.clear();
        brandField.clear();
        electronicsModelField.clear();
        warrantyField.clear();
        artistField.clear();
        yearCreatedField.clear();
        mediumField.clear();
        makeField.clear();
        vehicleModelField.clear();
        manufacturingYearField.clear();
        mileageField.clear();
    }

    private void showCreateMessage(String msg, boolean success) {
        createItemMessage.setText(msg);
        createItemMessage.getStyleClass().remove("success");
        if (success) createItemMessage.getStyleClass().add("success");
        setVisible(createItemMessage, true);
    }

    private void hideCreateMessage() {
        createItemMessage.setText("");
        setVisible(createItemMessage, false);
    }

    private static void setVisible(javafx.scene.Node node, boolean visible) {
        node.setVisible(visible);
        node.setManaged(visible);
    }

    private static String text(TextField field) {
        return field.getText() == null ? "" : field.getText().trim();
    }

    private static String required(TextField field, String name) {
        String value = text(field);
        if (value.isEmpty()) throw new IllegalArgumentException("Vui lòng nhập " + name + ".");
        return value;
    }

    private LocalDateTime parseStartTime() {
        try {
            startDatePicker.commitValue();
        } catch (DateTimeException e) {
            throw new IllegalArgumentException("Ngày bắt đầu không hợp lệ. Vui lòng chọn ngày trên lịch.");
        }
        LocalDate date     = startDatePicker.getValue();
        String    timeText = text(startTimeField);
        if (date == null)      throw new IllegalArgumentException("Vui lòng chọn ngày bắt đầu.");
        if (timeText.isEmpty()) throw new IllegalArgumentException("Vui lòng nhập giờ bắt đầu (HH:mm).");
        LocalTime time;
        try {
            time = LocalTime.parse(timeText, DateTimeFormatter.ofPattern("H:mm"));
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("Giờ bắt đầu không hợp lệ. Dùng định dạng HH:mm.");
        }
        LocalDateTime start;
        try {
            start = LocalDateTime.of(date, time);
        } catch (DateTimeException e) {
            throw new IllegalArgumentException("Thời gian bắt đầu không hợp lệ.");
        }
        if (!start.isAfter(LocalDateTime.now()))
            throw new IllegalArgumentException("Vui lòng chọn giờ bắt đầu trong tương lai.");
        return start;
    }

    private Duration parseDuration() {
        String minutesText = text(durationMinutesField);
        if (minutesText.isEmpty()) throw new IllegalArgumentException("Vui lòng nhập số phút kết thúc.");
        int minutes = parseNonNegative(minutesText, "Số phút");
        if (minutes == 0) throw new IllegalArgumentException("Khoảng thời gian kết thúc phải lớn hơn 0.");
        return Duration.ofMinutes(minutes);
    }

    private static int parseNonNegative(String value, String name) {
        try {
            int parsed = Integer.parseInt(value);
            if (parsed < 0) throw new IllegalArgumentException(name + " không được âm.");
            return parsed;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(name + " không hợp lệ.");
        }
    }

    private static String formatSpan(Duration span) {
        long hours = span.toHours();
        long mins  = span.toMinutesPart();
        if (hours > 0 && mins > 0) return hours + " giờ " + mins + " phút";
        if (hours > 0) return hours + " giờ";
        return mins + " phút";
    }

    private static int parseInt(TextField field, String name) {
        try {
            return Integer.parseInt(required(field, name));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(capitalize(name) + " không hợp lệ.");
        }
    }

    private static double parseDouble(TextField field, String name) {
        try {
            return Double.parseDouble(required(field, name).replace(",", "."));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(capitalize(name) + " không hợp lệ.");
        }
    }

    private static String capitalize(String value) {
        if (value == null || value.isEmpty()) return value;
        return Character.toUpperCase(value.charAt(0)) + value.substring(1);
    }

    private static String formatVnd(double amount) {
        return NumberFormat.getInstance(Locale.of("vi", "VN")).format(amount) + " ₫";
    }
}
