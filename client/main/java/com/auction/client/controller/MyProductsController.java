package com.auction.client.controller;

import com.auction.client.util.AuctionMapper;
import com.auction.client.util.SceneNavigator;
import com.auction.client.util.UserSession;
import com.auction.common.exception.DataAccessException;
import com.auction.common.model.Auction;
import com.auction.common.model.AuctionStatus;
import com.auction.common.model.item.Art;
import com.auction.common.model.item.Electronics;
import com.auction.common.model.item.Item;
import com.auction.common.model.item.Vehicle;
import com.auction.server.dao.impl.AuctionDaoImpl;
import com.auction.server.dao.impl.ItemDaoImpl;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.VBox;

import java.io.IOException;
import java.text.NumberFormat;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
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

    private final List<Auction>  myAuctions = new ArrayList<>();
    private final List<Item>     myItems    = new ArrayList<>();

    @FXML
    private void initialize() {
        itemTypeCombo.getItems().addAll(TYPE_ELECTRONICS, TYPE_ART, TYPE_VEHICLE);
        itemTypeCombo.valueProperty().addListener((obs, oldVal, newVal) -> updateTypeFields(newVal));
        updateTypeFields(null);
        loadFromDb();
        renderMyProducts();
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

        double price;
        try {
            price = Double.parseDouble(priceText.replace(".", "").replace(",", ""));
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

        String sellerId = UserSession.getInstance().getUserId();
        if (sellerId == null || sellerId.isBlank()) {
            showCreateMessage("Không xác định được tài khoản người bán. Vui lòng đăng nhập lại.", false); return;
        }

        Item item;
        try {
            item = buildItem(type, title, description, price, sellerId);
        } catch (IllegalArgumentException e) {
            showCreateMessage(e.getMessage(), false); return;
        }

        try {
            ItemDaoImpl    itemDao    = new ItemDaoImpl();
            AuctionDaoImpl auctionDao = new AuctionDaoImpl();
            itemDao.insert(item);
            Auction auction = new Auction(null, item.getId(), sellerId, price, 0.0, startTime, endTime);
            auction.setStatus(startTime.isAfter(LocalDateTime.now())
                    ? AuctionStatus.OPEN
                    : AuctionStatus.RUNNING);
            auctionDao.insert(auction);

            myItems.add(item);
            myAuctions.add(auction);

        } catch (DataAccessException e) {
            showCreateMessage("Lỗi lưu dữ liệu: " + e.getMessage(), false); return;
        }

        clearCreateForm();
        showCreateMessage("Đã tạo sản phẩm \"" + title + "\".", true);
        renderMyProducts();
    }

    private void loadFromDb() {
        myItems.clear();
        myAuctions.clear();

        String sellerId = UserSession.getInstance().getUserId();
        if (sellerId == null || sellerId.isBlank()) return;

        try {
            ItemDaoImpl    itemDao    = new ItemDaoImpl();
            AuctionDaoImpl auctionDao = new AuctionDaoImpl();

            List<Item>    items    = itemDao.findBySellerId(sellerId);
            List<Auction> auctions = auctionDao.findAll();

            for (Item item : items) {
                Auction matched = auctions.stream()
                        .filter(a -> a.getItemId().equals(item.getId()))
                        .findFirst().orElse(null);
                myItems.add(item);
                myAuctions.add(matched);
            }
        } catch (DataAccessException e) {
            System.err.println("[MyProductsController] Không thể tải sản phẩm: " + e.getMessage());
        }
    }

    private void renderMyProducts() {
        myProductsList.getChildren().clear();
        if (myItems.isEmpty()) {
            Label empty = new Label("Chưa có sản phẩm nào. Tạo sản phẩm ở form phía trên.");
            empty.getStyleClass().add("product-row-meta");
            myProductsList.getChildren().add(empty);
            return;
        }

        DateTimeFormatter clock = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
        for (int i = 0; i < myItems.size(); i++) {
            Item    item    = myItems.get(i);
            Auction auction = i < myAuctions.size() ? myAuctions.get(i) : null;

            VBox row = new VBox(4);
            row.getStyleClass().add("product-row");

            Label name = new Label(item.getTitle());
            name.getStyleClass().add("product-row-title");

            Label meta = new Label(categoryLabel(item) + "  ·  " + formatVnd(item.getStartingPrice())
                    + "  ·  " + extraSummary(item));
            meta.getStyleClass().add("product-row-meta");
            meta.setWrapText(true);

            row.getChildren().addAll(name, meta);

            if (auction != null) {
                com.auction.client.model.AuctionStatus clientStatus = AuctionMapper.mapStatus(auction.getStatus());
                Label statusLbl = new Label(clientStatus.getLabel());
                statusLbl.getStyleClass().add("product-row-meta");

                Label schedule = new Label("Bắt đầu " + auction.getStartTime().format(clock)
                        + "  ·  Kết thúc " + auction.getEndTime().format(clock)
                        + "  ·  " + formatSpan(Duration.between(auction.getStartTime(), auction.getEndTime()))
                        + "  ·  " + clientStatus.getLabel());
                schedule.getStyleClass().add("product-row-meta");
                schedule.setWrapText(true);
                row.getChildren().add(schedule);
            }

            myProductsList.getChildren().add(row);
        }
    }

    private void updateTypeFields(String type) {
        setVisible(electronicsFields, TYPE_ELECTRONICS.equals(type));
        setVisible(artFields,         TYPE_ART.equals(type));
        setVisible(vehicleFields,     TYPE_VEHICLE.equals(type));
        hideCreateMessage();
    }

    private Item buildItem(String type, String title, String description, double price, String sellerId) {
        return switch (type) {
            case TYPE_ELECTRONICS -> new Electronics(
                    null, title, description, price, sellerId,
                    required(brandField, "thương hiệu"),
                    required(electronicsModelField, "model"),
                    parseInt(warrantyField, "số tháng bảo hành"));
            case TYPE_ART -> new Art(
                    null, title, description, price, sellerId,
                    required(artistField, "nghệ sĩ"),
                    parseInt(yearCreatedField, "năm sáng tác"),
                    required(mediumField, "chất liệu"));
            case TYPE_VEHICLE -> new Vehicle(
                    null, title, description, price, sellerId,
                    required(makeField, "hãng xe"),
                    required(vehicleModelField, "dòng xe"),
                    parseInt(manufacturingYearField, "năm sản xuất"),
                    parseDouble(mileageField, "số km"));
            default -> throw new IllegalArgumentException("Loại sản phẩm không hỗ trợ.");
        };
    }

    private static String categoryLabel(Item item) {
        return switch (item.getCategory()) {
            case "ELECTRONICS" -> TYPE_ELECTRONICS;
            case "ART"         -> TYPE_ART;
            case "VEHICLE"     -> TYPE_VEHICLE;
            default            -> item.getCategory();
        };
    }

    private static String extraSummary(Item item) {
        if (item instanceof Electronics e) {
            return e.getBrand() + " " + e.getModel() + " · BH " + e.getWarrantyMonths() + " tháng";
        }
        if (item instanceof Art a) {
            return a.getArtist() + " · " + a.getYearCreated() + " · " + a.getMedium();
        }
        if (item instanceof Vehicle v) {
            return v.getMake() + " " + v.getModelName() + " · " + v.getManufacturingYear()
                    + " · " + v.getMileage() + " km";
        }
        return "";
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
        LocalDate date     = startDatePicker.getValue();
        String    timeText = text(startTimeField);
        if (date == null && timeText.isEmpty()) return LocalDateTime.now();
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
        if (start.isBefore(LocalDateTime.now()))
            throw new IllegalArgumentException("Thời gian bắt đầu phải từ bây giờ trở đi.");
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
